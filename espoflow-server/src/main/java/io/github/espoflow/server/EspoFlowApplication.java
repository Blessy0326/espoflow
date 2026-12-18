package io.github.espoflow.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Starts the EspoFlow automation service. */
@SpringBootApplication
public class EspoFlowApplication {

  public static void main(String[] args) {
    SpringApplication.run(EspoFlowApplication.class, args);
  }
}
