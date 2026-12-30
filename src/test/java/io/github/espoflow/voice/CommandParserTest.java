package io.github.espoflow.voice;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CommandParserTest {

  private final CommandParser parser = new CommandParser();

  @Test
  void parsesNameOnly() {
    assertThat(parser.parse("create a contact named john smith"))
        .contains(new CreateContactCommand("John", "Smith", "", ""));
  }

  @Test
  void parsesSpokenEmailAndPhone() {
    assertThat(
            parser.parse(
                "add new contact anna meyer with email anna dot meyer at example dot com"
                    + " and phone plus four nine one five one double two three"))
        .contains(new CreateContactCommand("Anna", "Meyer", "anna.meyer@example.com", "+49151223"));
  }

  @Test
  void parsesTypedValues() {
    assertThat(parser.parse("Create contact John Smith, email john@example.com, phone 555 1234."))
        .contains(new CreateContactCommand("John", "Smith", "john@example.com", "5551234"));
  }

  @Test
  void singleNameBecomesLastName() {
    assertThat(parser.parse("create contact called madonna"))
        .contains(new CreateContactCommand("", "Madonna", "", ""));
  }

  @Test
  void toleratesCommonMishearings() {
    assertThat(
            parser.parse(
                "create or contact names lucas miller with email lucas and example dot com"
                    + " and phone plus one two zero two five five five zero one for free"))
        .contains(new CreateContactCommand("Lucas", "Miller", "lucas@example.com", "+12025550143"));
  }

  @Test
  void toleratesMisheardStart() {
    assertThat(parser.parse("three eight the contact named anna taylor"))
        .contains(new CreateContactCommand("Anna", "Taylor", "", ""));
    assertThat(parser.parse("create the contact named anna taylor"))
        .contains(new CreateContactCommand("Anna", "Taylor", "", ""));
  }

  @Test
  void ignoresOtherRequests() {
    assertThat(parser.parse("delete the contact named anna taylor")).isEmpty();
    assertThat(parser.parse("open the contact named anna taylor")).isEmpty();
    assertThat(parser.parse("move the opportunity to closed won")).isEmpty();
    assertThat(parser.parse("create contact")).isEmpty();
  }
}
