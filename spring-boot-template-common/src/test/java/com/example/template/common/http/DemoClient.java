package com.example.template.common.http;

import retrofit2.Call;
import retrofit2.http.GET;

/**
 * Test-only Retrofit client used by the common-module HTTP tests.
 *
 * <p>Lives in the scanned {@code com.example.template.common.http} package so the
 * registrar and factory-bean tests have a concrete client interface to discover.
 */
@RetrofitClient(clientName = "demo-client")
public interface DemoClient {

    @GET("/api/health")
    Call<String> health();
}
