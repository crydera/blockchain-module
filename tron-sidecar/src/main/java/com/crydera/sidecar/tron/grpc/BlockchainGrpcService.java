package com.crydera.sidecar.tron.grpc;

import com.crydera.proto.blockchain.v1.BlockchainServiceGrpc;
import com.crydera.proto.blockchain.v1.CreateDepositAddressRequest;
import com.crydera.proto.blockchain.v1.CreateDepositAddressResponse;
import com.crydera.proto.blockchain.v1.GetBalanceRequest;
import com.crydera.proto.blockchain.v1.GetBalanceResponse;
import com.crydera.proto.blockchain.v1.GetTransactionRequest;
import com.crydera.proto.blockchain.v1.GetTransactionResponse;
import com.crydera.proto.blockchain.v1.InitiateWithdrawalRequest;
import com.crydera.proto.blockchain.v1.InitiateWithdrawalResponse;
import com.crydera.proto.common.v1.Address;
import com.crydera.proto.common.v1.Money;
import com.crydera.proto.common.v1.Network;
import com.crydera.sidecar.tron.chain.TronClient;
import com.crydera.sidecar.tron.domain.DepositAddress;
import com.crydera.sidecar.tron.repo.PaymentWatchRepository;
import com.crydera.sidecar.tron.repo.WithdrawalTxRepository;
import com.crydera.sidecar.tron.service.AddressAllocator;
import com.crydera.sidecar.tron.service.WithdrawalService;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.devh.boot.grpc.server.service.GrpcService;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Slf4j
@GrpcService
@RequiredArgsConstructor
public class BlockchainGrpcService extends BlockchainServiceGrpc.BlockchainServiceImplBase {

    private final AddressAllocator allocator;
    private final PaymentWatchRepository watchRepo;
    private final WithdrawalTxRepository withdrawalTxRepo;
    private final TronClient tronClient;
    private final WithdrawalService withdrawalService;

    @Override
    @Transactional
    public void createDepositAddress(CreateDepositAddressRequest req,
                                     StreamObserver<CreateDepositAddressResponse> obs) {
        UUID context = parseUuid(firstNonBlank(req.getWalletId(), req.getMerchantId()));
        if (context == null) {
            obs.onError(Status.INVALID_ARGUMENT
                    .withDescription("walletId or merchantId required")
                    .asRuntimeException());
            return;
        }
        DepositAddress addr = allocator.allocate(context);
        log.info("[grpc] CreateDepositAddress network={} context={} -> {}",
                req.getNetwork(), context, addr.getAddress());

        obs.onNext(CreateDepositAddressResponse.newBuilder()
                .setAddress(Address.newBuilder()
                        .setNetwork(req.getNetwork() == Network.NETWORK_UNSPECIFIED ? Network.NETWORK_TRON : req.getNetwork())
                        .setValue(addr.getAddress())
                        .build())
                .build());
        obs.onCompleted();
    }

    @Override
    public void initiateWithdrawal(InitiateWithdrawalRequest req,
                                   StreamObserver<InitiateWithdrawalResponse> obs) {
        UUID idempotencyKey = parseUuid(req.getIdempotencyKey());
        UUID paymentId = idempotencyKey != null ? idempotencyKey : UUID.randomUUID();
        try {
            WithdrawalService.BroadcastResult result = withdrawalService.handleGrpc(
                    paymentId,
                    req.getFromWalletId(),
                    req.getToAddress(),
                    req.getAmount().getAmount(),
                    req.getAmount().getCurrency()
            );

            log.info("[grpc] InitiateWithdrawal network={} from={} to={} amount={}{} -> {}",
                    req.getNetwork(), req.getFromWalletId(), req.getToAddress(),
                    req.getAmount().getAmount(), req.getAmount().getCurrency(), result.txHash());

            obs.onNext(InitiateWithdrawalResponse.newBuilder()
                    .setTxHash(result.txHash())
                    .setStatus(result.status())
                    .build());
            obs.onCompleted();
        } catch (IllegalArgumentException e) {
            obs.onError(Status.INVALID_ARGUMENT
                    .withDescription(e.getMessage())
                    .asRuntimeException());
        } catch (Exception e) {
            log.warn("initiateWithdrawal failed: {}", e.getMessage(), e);
            obs.onError(Status.UNAVAILABLE
                    .withDescription("withdrawal broadcast failed: " + e.getMessage())
                    .asRuntimeException());
        }
    }

    @Override
    public void getBalance(GetBalanceRequest req, StreamObserver<GetBalanceResponse> obs) {
        BigDecimal balance;
        try {
            log.info("Calling get balance, address={}", req.getAddress());
            balance = tronClient.getTrc20Balance(req.getAddress());
        } catch (Exception e) {
            log.warn("getBalance for {} failed: {}", req.getAddress(), e.getMessage());
            obs.onError(Status.UNAVAILABLE
                    .withDescription("could not fetch balance: " + e.getMessage())
                    .asRuntimeException());
            return;
        }
        obs.onNext(GetBalanceResponse.newBuilder()
                .setBalance(Money.newBuilder()
                        .setAmount(balance.toPlainString())
                        .setCurrency("USDT")
                        .build())
                .build());
        obs.onCompleted();
    }

    @Override
    public void getTransaction(GetTransactionRequest req, StreamObserver<GetTransactionResponse> obs) {
        String hash = req.getTxHash();
        var withdrawal = withdrawalTxRepo.findByTxHash(hash);
        if (withdrawal.isPresent()) {
            var w = withdrawal.get();
            long confirmations = (w.getStatus() == com.crydera.sidecar.tron.domain.WithdrawalTx.Status.CONFIRMED
                    && w.getBlockNumber() != null)
                    ? Math.max(0, currentHead() - w.getBlockNumber())
                    : 0;
            obs.onNext(GetTransactionResponse.newBuilder()
                    .setTxHash(hash)
                    .setStatus(w.getStatus().name())
                    .setAmount(Money.newBuilder()
                            .setAmount(w.getAmount().toPlainString())
                            .setCurrency(w.getCurrency())
                            .build())
                    .setConfirmations(confirmations)
                    .build());
            obs.onCompleted();
            return;
        }

        watchRepo.findAll().stream()
                .filter(w -> hash.equalsIgnoreCase(w.getDetectedTxHash()))
                .findFirst()
                .ifPresentOrElse(
                        w -> {
                            obs.onNext(GetTransactionResponse.newBuilder()
                                    .setTxHash(hash)
                                    .setStatus(w.getStatus().name())
                                    .setAmount(Money.newBuilder()
                                            .setAmount(w.getExpectedAmount().toPlainString())
                                            .setCurrency(w.getCurrency())
                                            .build())
                                    .setConfirmations(w.getStatus().name().equals("CONFIRMED") ? 19 : 0)
                                    .build());
                            obs.onCompleted();
                        },
                        () -> obs.onError(Status.NOT_FOUND
                                .withDescription("transaction not found: " + hash)
                                .asRuntimeException())
                );
    }

    private long currentHead() {
        try {
            return tronClient.getLatestBlockNumber();
        } catch (Exception e) {
            return 0L;
        }
    }

    private static UUID parseUuid(String value) {
        if (value == null || value.isBlank()) return null;
        try { return UUID.fromString(value); } catch (IllegalArgumentException e) { return null; }
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) if (v != null && !v.isBlank()) return v;
        return null;
    }
}
