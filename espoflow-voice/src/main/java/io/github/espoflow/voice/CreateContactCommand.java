package io.github.espoflow.voice;

import java.util.Objects;

/**
 * A request to create a Contact in EspoCRM.
 *
 * @param firstName first name, may be empty
 * @param lastName last name, required by EspoCRM
 * @param email email address, may be empty
 * @param phone phone number, may be empty
 */
public record CreateContactCommand(String firstName, String lastName, String email, String phone) {

  public CreateContactCommand {
    firstName = Objects.requireNonNullElse(firstName, "");
    lastName = Objects.requireNonNull(lastName, "lastName");
    email = Objects.requireNonNullElse(email, "");
    phone = Objects.requireNonNullElse(phone, "");
    if (lastName.isBlank()) {
      throw new IllegalArgumentException("A contact needs at least a last name");
    }
  }

  /** A one-line summary to read back to the user. */
  public String describe() {
    StringBuilder sb = new StringBuilder("Create contact ");
    sb.append((firstName + " " + lastName).strip());
    if (!email.isEmpty()) {
      sb.append(", email ").append(email);
    }
    if (!phone.isEmpty()) {
      sb.append(", phone ").append(phone);
    }
    return sb.toString();
  }
}
