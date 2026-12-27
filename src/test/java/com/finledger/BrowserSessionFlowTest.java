package com.finledger;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * The exact flow the Angular app performs, over real HTTP against an embedded server: obtain the XSRF-TOKEN cookie,
 * echo it in X-XSRF-TOKEN, register, use the session cookie, log out.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BrowserSessionFlowTest extends IntegrationTest {
    @LocalServerPort int port;

    private final CookieManager cookies = new CookieManager();
    private final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).build();

    private HttpResponse<String> send(String method, String path, String json, boolean withToken) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json))
            .header("Content-Type", "application/json");
        if (withToken) builder.header("X-XSRF-TOKEN", token());
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String token() {
        return cookies.getCookieStore().getCookies().stream().filter(c -> c.getName().equals("XSRF-TOKEN"))
            .map(HttpCookie::getValue).findFirst().orElse("");
    }

    @Test
    void registerUseSessionAndLogout() throws Exception {
        assertThat(send("GET", "/api/auth/csrf", null, false).statusCode()).isEqualTo(200);
        assertThat(token()).isNotBlank();

        String body = "{\"email\":\"" + uniqueEmail("flow") + "\",\"fullName\":\"Flow User\",\"password\":\"" + PASSWORD + "\"}";
        assertThat(send("POST", "/api/auth/register", body, false).statusCode()).as("missing CSRF header").isEqualTo(403);
        var registered = send("POST", "/api/auth/register", body, true);
        assertThat(registered.statusCode()).isEqualTo(201);
        assertThat(registered.headers().allValues("set-cookie")).anyMatch(c -> c.startsWith("JSESSIONID") && c.contains("HttpOnly"));

        assertThat(send("GET", "/api/auth/me", null, false).statusCode()).isEqualTo(200);
        assertThat(send("GET", "/api/ledger/account", null, false).body()).contains("\"balance\":0.00");
        assertThat(send("GET", "/api/admin/stats", null, false).statusCode()).isEqualTo(403);

        assertThat(send("POST", "/api/auth/logout", null, true).statusCode()).isEqualTo(204);
        assertThat(send("GET", "/api/auth/me", null, false).statusCode()).isEqualTo(401);
    }
}
