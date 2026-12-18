package io.github.espoflow.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class EspoClientTest {

  @Test
  void buildsApiUrlFromBaseUrl() {
    EspoClient client = EspoClient.builder().baseUrl("https://crm.example.com/").build();

    assertThat(client.baseUrl()).hasToString("https://crm.example.com");
    assertThat(client.apiUrl()).hasToString("https://crm.example.com/api/v1/");
  }

  @Test
  void rejectsRelativeUrl() {
    assertThatThrownBy(() -> EspoClient.builder().baseUrl("crm.example.com").build())
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void requiresBaseUrl() {
    assertThatThrownBy(() -> EspoClient.builder().build()).isInstanceOf(NullPointerException.class);
  }
}
