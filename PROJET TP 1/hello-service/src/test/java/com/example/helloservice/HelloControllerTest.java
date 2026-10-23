package com.example.helloservice;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HelloControllerTest {

    private final HelloController controller = new HelloController();

    @Test
    void retourneLeNomFourni() {
        assertThat(controller.hello("Alice")).isEqualTo("Hello Alice!");
    }

    @Test
    void retourneHelloWorldSansNom() {
        assertThat(controller.hello(null)).isEqualTo("Hello World!");
        assertThat(controller.hello("  ")).isEqualTo("Hello World!");
    }
}
