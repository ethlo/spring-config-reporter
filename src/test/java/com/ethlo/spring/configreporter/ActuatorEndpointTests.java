package com.ethlo.spring.configreporter;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import com.ethlo.spring.configreporter.app.TestApplication;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = TestApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "management.endpoints.web.exposure.include=configusage", "config-reporter.log.mode=SUMMARY"})
class ActuatorEndpointTests
{
    @LocalServerPort
    int port;

    @Test
    void endpointReturnsReport() throws Exception
    {
        String body = get("/actuator/configusage");
        assertThat(body).contains("\"summary\"").contains("\"demo.typo-property\"").contains("\"server.port\"");
    }

    @Test
    void endpointReturnsSingleProperty() throws Exception
    {
        String body = get("/actuator/configusage/demo.name");
        assertThat(body).contains("\"name\":\"demo.name\"")
                .contains("\"used\":true")
                .contains("classpath-name")
                .contains("code-name");
    }

    private String get(String path) throws Exception
    {
        HttpResponse<String> response = HttpClient.newHttpClient()
                .send(HttpRequest.newBuilder(URI.create("http://localhost:" + this.port + path)).build(),
                        HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return response.body();
    }
}
