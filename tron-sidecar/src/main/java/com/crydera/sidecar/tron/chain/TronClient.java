package com.crydera.sidecar.tron.chain;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import org.tron.trident.abi.datatypes.Address;
import org.tron.trident.abi.datatypes.Function;
import org.tron.trident.abi.datatypes.Type;
import org.tron.trident.abi.datatypes.generated.Uint256;
import org.tron.trident.core.ApiWrapper;
import org.tron.trident.core.key.KeyPair;
import org.tron.trident.core.transaction.TransactionBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class TronClient {

    private final OkHttpClient http = new OkHttpClient.Builder()
            .callTimeout(Duration.ofSeconds(10))
            .build();
    private final ObjectMapper mapper = new ObjectMapper();

    @Value("${tron.tron-grid.base-url}")
    private String baseUrl;

    @Value("${tron.tron-grid.api-key:}")
    private String apiKey;

    @Value("${tron.usdt-contract}")
    private String usdtContract;

    @Value("${tron.withdrawal.fee-limit-sun:100000000}")
    private long withdrawalFeeLimitSun;

    @Value("${tron.withdrawal.usdt-decimals:6}")
    private int usdtDecimals;

    public List<Trc20Transfer> getTrc20Transfers(String address, long sinceMillis) throws IOException {
        HttpUrl url = HttpUrl.parse(baseUrl + "/v1/accounts/" + address + "/transactions/trc20")
                .newBuilder()
                .addQueryParameter("only_to", "true")
                .addQueryParameter("contract_address", usdtContract)
                .addQueryParameter("min_timestamp", String.valueOf(sinceMillis))
                .addQueryParameter("limit", "50")
                .build();

        Request.Builder rb = new Request.Builder().url(url);
        if (!apiKey.isBlank()) rb.header("TRON-PRO-API-KEY", apiKey);

        try (Response res = http.newCall(rb.build()).execute()) {
            if (!res.isSuccessful()) {
                throw new IOException("TronGrid " + res.code() + ": " + (res.body() != null ? res.body().string() : ""));
            }
            JsonNode root = mapper.readTree(res.body().byteStream());
            JsonNode data = root.get("data");
            List<Trc20Transfer> out = new ArrayList<>();
            if (data != null && data.isArray()) {
                for (JsonNode n : data) {
                    
                    BigInteger raw = new BigInteger(n.path("value").asText("0"));
                    BigDecimal amount = new BigDecimal(raw).movePointLeft(6);
                    out.add(new Trc20Transfer(
                            n.path("transaction_id").asText(),
                            n.path("from").asText(),
                            n.path("to").asText(),
                            amount,
                            n.path("block_timestamp").asLong()
                    ));
                }
            }
            return out;
        }
    }

    public long getLatestBlockNumber() throws IOException {
        Request r = new Request.Builder()
                .url(baseUrl + "/wallet/getnowblock")
                .post(RequestBody.create(new byte[0], MediaType.parse("application/json")))
                .build();
        try (Response res = http.newCall(r).execute()) {
            JsonNode root = mapper.readTree(res.body().byteStream());
            return root.path("block_header").path("raw_data").path("number").asLong();
        }
    }

    public BigDecimal getTrc20Balance(String address) throws IOException {
        
        byte[] decoded = org.tron.trident.utils.Base58Check.base58ToBytes(address);
        if (decoded.length != 21) throw new IOException("invalid TRON address: " + address);
        StringBuilder paramHex = new StringBuilder();
        for (int i = 0; i < 12; i++) paramHex.append("00");          
        for (int i = 1; i < 21; i++) paramHex.append(String.format("%02x", decoded[i]));

        String requestBody = """
                {"owner_address":"%s","contract_address":"%s","function_selector":"balanceOf(address)","parameter":"%s","visible":true}
                """.formatted(address, usdtContract, paramHex.toString().toUpperCase());

        Request.Builder rb = new Request.Builder()
                .url(baseUrl + "/wallet/triggerconstantcontract")
                .post(RequestBody.create(requestBody.getBytes(), MediaType.parse("application/json")));
        if (!apiKey.isBlank()) rb.header("TRON-PRO-API-KEY", apiKey);

        try (Response res = http.newCall(rb.build()).execute()) {
            if (!res.isSuccessful()) {
                throw new IOException("TronGrid " + res.code() + ": "
                        + (res.body() != null ? res.body().string() : ""));
            }
            JsonNode root = mapper.readTree(res.body().byteStream());
            JsonNode constResult = root.get("constant_result");
            if (constResult == null || !constResult.isArray() || constResult.isEmpty()) {
                return BigDecimal.ZERO;
            }
            String hex = constResult.get(0).asText("");
            if (hex.isBlank()) return BigDecimal.ZERO;
            BigInteger units = new BigInteger(hex, 16);
            return new BigDecimal(units).movePointLeft(6);
        }
    }

    public long getTransactionBlockNumber(String txHash) throws IOException {
        String body = "{\"value\":\"" + txHash + "\"}";
        Request.Builder rb = new Request.Builder()
                .url(baseUrl + "/walletsolidity/gettransactioninfobyid")
                .post(RequestBody.create(body.getBytes(), MediaType.parse("application/json")));
        if (!apiKey.isBlank()) rb.header("TRON-PRO-API-KEY", apiKey);

        try (Response res = http.newCall(rb.build()).execute()) {
            if (!res.isSuccessful()) return 0L;
            JsonNode root = mapper.readTree(res.body().byteStream());
            return root.path("blockNumber").asLong(0L);
        }
    }

    public String broadcastUsdtTransfer(String fromAddress,
                                        String privateKey,
                                        String toAddress,
                                        BigDecimal amount) throws IOException {
        validateTransferRequest(fromAddress, privateKey, toAddress, amount);

        BigInteger rawAmount = toRawUsdtAmount(amount);
        if (rawAmount.compareTo(BigInteger.valueOf(Long.MAX_VALUE)) > 0) {
            throw new IOException("amount too large for TRON SDK transfer");
        }

        ApiWrapper wrapper = ApiWrapper.ofNile(privateKey);
        try {
            Function transfer = new Function(
                    "transfer",
                    List.of(new Address(toAddress), new Uint256(rawAmount)),
                    Collections.emptyList()
            );

            TransactionBuilder tx = wrapper.triggerCall(fromAddress, usdtContract, transfer);
            tx.setFeeLimit(withdrawalFeeLimitSun);

            return wrapper.broadcastTransaction(wrapper.signTransaction(tx.build(), new KeyPair(privateKey)));
        } catch (Exception e) {
            throw new IOException("broadcast failed: " + e.getMessage(), e);
        } finally {
            wrapper.close();
        }
    }

    public TxStatus getTransactionStatus(String txHash) throws IOException {
        String body = "{\"value\":\"" + txHash + "\"}";
        Request.Builder rb = new Request.Builder()
                .url(baseUrl + "/walletsolidity/gettransactioninfobyid")
                .post(RequestBody.create(body.getBytes(), MediaType.parse("application/json")));
        if (!apiKey.isBlank()) rb.header("TRON-PRO-API-KEY", apiKey);

        try (Response res = http.newCall(rb.build()).execute()) {
            if (!res.isSuccessful()) {
                throw new IOException("TronGrid " + res.code() + ": "
                        + (res.body() != null ? res.body().string() : ""));
            }

            JsonNode root = mapper.readTree(res.body().byteStream());
            if (root == null || root.isMissingNode() || root.isEmpty()) {
                return new TxStatus(false, false, 0L, null);
            }

            long blockNumber = root.path("blockNumber").asLong(0L);
            String receiptResult = root.path("receipt").path("result").asText("");
            if ("SUCCESS".equalsIgnoreCase(receiptResult)) {
                return new TxStatus(true, false, blockNumber, null);
            }
            if (!receiptResult.isBlank()) {
                return new TxStatus(true, true, blockNumber, receiptResult);
            }

            return new TxStatus(true, false, blockNumber, null);
        }
    }

    private void validateTransferRequest(String fromAddress,
                                         String privateKey,
                                         String toAddress,
                                         BigDecimal amount) throws IOException {
        if (fromAddress == null || fromAddress.isBlank()) throw new IOException("fromAddress is blank");
        if (privateKey == null || privateKey.isBlank()) throw new IOException("privateKey is blank");
        if (toAddress == null || toAddress.isBlank()) throw new IOException("toAddress is blank");
        if (amount == null) throw new IOException("amount is null");
        if (amount.signum() <= 0) throw new IOException("amount must be positive");
    }

    private BigInteger toRawUsdtAmount(BigDecimal amount) throws IOException {
        try {
            return amount.movePointRight(usdtDecimals).toBigIntegerExact();
        } catch (ArithmeticException e) {
            throw new IOException("amount must have at most " + usdtDecimals + " decimal places", e);
        }
    }

    public record TxStatus(boolean found, boolean failed, long blockNumber, String failureReason) {}

    public record Trc20Transfer(String txHash, String from, String to, BigDecimal amount, long blockTimestamp) {}
}
