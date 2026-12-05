package com.example.template.common.json;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * Test-only DTO used by {@link JsonHelperTest}. Lives in the common module so the
 * utility tests don't depend on the application module (which would create a
 * circular dependency).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TestUserDto implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;
    private String username;
    private String email;
    private Integer age;
}