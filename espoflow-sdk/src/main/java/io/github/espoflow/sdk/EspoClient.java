package io.github.espoflow.sdk;

import java.net.URI;
import java.util.Objects;

/**
 * Entry point for talking to an EspoCRM instance over its REST API.
 *
 * <p>Milestone 1 only holds the connection settings. Authentication, CRUD and search arrive in
 * milestone 2.
 */
public final class EspoClient {

  private final URI baseUrl;

  private EspoClient(URI baseUrl) {
    this.baseUrl = baseUrl;
  }

  /** Starts building a client. */
  public static Builder builder() {
    return new Builder();
  }

  /** The EspoCRM site URL, without a trailing slash. */
  public URI baseUrl() {
    return baseUrl;
  }

  /** The REST API root, for example {@code https://crm.example.com/api/v1/}. */
  public URI apiUrl() {
    return URI.create(baseUrl + "/api/v1/");
  }

  /** Builds an {@link EspoClient}. */
  public static final class Builder {
    private String baseUrl;

    private Builder() {}

    /** Sets the EspoCRM site URL, such as {@code https://crm.example.com}. */
    public Builder baseUrl(String baseUrl) {
      this.baseUrl = baseUrl;
      return this;
    }

    /** Creates the client. */
    public EspoClient build() {
      Objects.requireNonNull(baseUrl, "baseUrl is required");
      String trimmed = baseUrl.strip();
      while (trimmed.endsWith("/")) {
        trimmed = trimmed.substring(0, trimmed.length() - 1);
      }
      URI uri = URI.create(trimmed);
      if (uri.getScheme() == null || uri.getHost() == null) {
        throw new IllegalArgumentException("baseUrl must be an absolute http(s) URL: " + baseUrl);
      }
      return new EspoClient(uri);
    }
  }
}
