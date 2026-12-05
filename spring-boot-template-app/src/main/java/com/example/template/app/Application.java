package com.example.template.app;

import com.example.template.common.http.EnableRetrofitClients;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Application entry point for the Spring Boot template.
 *
 * <p>{@link EnableRetrofitClients} triggers MyBatis-style auto-registration of every
 * {@link com.example.template.common.http.RetrofitClient}-annotated interface in the
 * application's {@code client} package and the shared {@code common.http} package.
 *
 * <p>Mapper scanning lives on {@link com.example.template.app.config.MyBatisConfig} so that
 * slice tests (like {@code @WebMvcTest}) can opt out of the data layer via
 * {@code excludeFilters} without needing to suppress the scan.
 */
@SpringBootApplication
@EnableRetrofitClients({"com.example.template.app.client", "com.example.template.common.http"})
public class Application {

    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}