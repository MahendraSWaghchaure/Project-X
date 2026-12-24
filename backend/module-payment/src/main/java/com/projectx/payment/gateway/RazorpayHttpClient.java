package com.projectx.payment.gateway;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Thin JSON-over-HTTPS wrapper around Razorpay's REST API (https://razorpay.com/docs/api/) - both
 * the standard Orders/Payments API and RazorpayX's Contacts/Fund Accounts/Payouts API live under
 * the same https://api.razorpay.com/v1 host and the same key_id:key_secret Basic Auth, so one
 * client serves both RazorpayOrderService and RazorpayPayoutClient.
 */
@Component
class RazorpayHttpClient {

    private static final String BASE_URL = "https://api.razorpay.com/v1";
    private static final ParameterizedTypeReference<Map<String, Object>> JSON_MAP = new ParameterizedTypeReference<>() {};

    /**
     * Without explicit timeouts a hung gateway call holds a request thread indefinitely (security
     * assessment pass 2, DoS section). One shared HttpClient also replaces a new connection pool per call.
     */
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    static final Duration READ_TIMEOUT = Duration.ofSeconds(20);

    private final RazorpayProperties properties;
    private final JdkClientHttpRequestFactory requestFactory;

    RazorpayHttpClient(RazorpayProperties properties) {
        this.properties = properties;
        this.requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build());
        this.requestFactory.setReadTimeout(READ_TIMEOUT);
    }

    private RestClient client(String keyId, String keySecret) {
        return RestClient.builder()
                .baseUrl(BASE_URL)
                .requestFactory(requestFactory)
                .defaultHeaders(headers -> headers.setBasicAuth(keyId, keySecret))
                .build();
    }

    Map<String, Object> post(String path, Map<String, Object> body) {
        try {
            return client(properties.getKeyId(), properties.getKeySecret())
                    .post().uri(path).body(body).retrieve().body(JSON_MAP);
        } catch (RestClientResponseException e) {
            // e (and its response body) is preserved as the cause for server-side logging - kept out
            // of the exception's own message since that message ends up in PaymentExceptionHandler's
            // client response and PayrollRecord.failureReason, both of which reach real API callers,
            // and a raw third-party response body has no business leaking to either.
            throw new PaymentGatewayException("Razorpay API call to " + path + " failed with status " + e.getStatusCode(), e);
        } catch (ResourceAccessException e) {
            // Timeout or network failure: same clean gateway error instead of a raw 500.
            throw new PaymentGatewayException("Razorpay API call to " + path + " did not complete (timeout or network error)", e);
        }
    }

    Map<String, Object> get(String path) {
        try {
            return client(properties.getKeyId(), properties.getKeySecret())
                    .get().uri(path).retrieve().body(JSON_MAP);
        } catch (RestClientResponseException e) {
            // e (and its response body) is preserved as the cause for server-side logging - kept out
            // of the exception's own message since that message ends up in PaymentExceptionHandler's
            // client response and PayrollRecord.failureReason, both of which reach real API callers,
            // and a raw third-party response body has no business leaking to either.
            throw new PaymentGatewayException("Razorpay API call to " + path + " failed with status " + e.getStatusCode(), e);
        } catch (ResourceAccessException e) {
            // Timeout or network failure: same clean gateway error instead of a raw 500.
            throw new PaymentGatewayException("Razorpay API call to " + path + " did not complete (timeout or network error)", e);
        }
    }
}
