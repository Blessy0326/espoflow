package io.github.espoflow.voice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a spoken (or typed) sentence into a {@link CreateContactCommand}.
 *
 * <p>Speech-to-text engines return lowercase words, so the parser understands spoken forms such as
 * "john at example dot com" and "five five five one two three four". Examples it accepts:
 *
 * <ul>
 *   <li>"create a contact named john smith"
 *   <li>"add new contact anna meyer with email anna at example dot com"
 *   <li>"create contact john smith email john@example.com phone plus four nine one five one"
 * </ul>
 */
public final class CommandParser {

  /** A clear request: "create a contact ...", "add new contact ...". */
  private static final Pattern INTENT =
      Pattern.compile(
          "^(?:please\\s+)?(?:create|add|make|new|save)\\s+(?:(?:a|an|or|uh|the)\\s+)?(?:new\\s+)?"
              + "contact\\b(.*)$");

  /**
   * Fallback when the first words were misheard ("three eight the contact named anna taylor"):
   * anything before "contact", as long as the words after it give a name. The user still reviews
   * the text before it is sent, so this only saves them retyping the start.
   */
  private static final Pattern LOOSE_INTENT =
      Pattern.compile(
          "^(?!.*\\b(?:delete|remove|update|edit|change|move|find|search|show|open|list)\\b)"
              + "(?:\\S+\\s+){0,4}?contact\\s+((?:named|name|names|called)\\s+.+)$");

  private static final Pattern FIELD_KEYWORD =
      Pattern.compile("\\b(?:(?:and\\s+)?(?:with\\s+)?(?:an?\\s+)?(email|phone|mobile))\\b");

  private static final Map<String, String> DIGITS =
      Map.ofEntries(
          Map.entry("zero", "0"),
          Map.entry("oh", "0"),
          Map.entry("o", "0"),
          Map.entry("one", "1"),
          Map.entry("two", "2"),
          Map.entry("three", "3"),
          Map.entry("four", "4"),
          Map.entry("five", "5"),
          Map.entry("six", "6"),
          Map.entry("seven", "7"),
          Map.entry("eight", "8"),
          Map.entry("nine", "9"),
          // Words speech recognizers often hear instead of digits.
          Map.entry("won", "1"),
          Map.entry("to", "2"),
          Map.entry("too", "2"),
          Map.entry("tree", "3"),
          Map.entry("free", "3"),
          Map.entry("for", "4"),
          Map.entry("fore", "4"),
          Map.entry("ate", "8"));

  private static final List<String> NAME_FILLERS =
      List.of("named", "name", "names", "called", "for", "with name");

  /** Returns the command, or empty if the sentence is not a "create contact" request. */
  public Optional<CreateContactCommand> parse(String utterance) {
    if (utterance == null) {
      return Optional.empty();
    }
    String text = utterance.toLowerCase(Locale.ROOT).replaceAll("[,!?]", " ").strip();
    text = text.replaceAll("\\s+", " ").replaceAll("\\.$", "");
    Matcher intent = INTENT.matcher(text);
    if (!intent.matches()) {
      intent = LOOSE_INTENT.matcher(text);
      if (!intent.matches()) {
        return Optional.empty();
      }
    }
    String rest = intent.group(1).strip();

    String namePart = rest;
    String email = "";
    String phone = "";

    Matcher keyword = FIELD_KEYWORD.matcher(rest);
    List<int[]> marks = new ArrayList<>();
    List<String> kinds = new ArrayList<>();
    while (keyword.find()) {
      marks.add(new int[] {keyword.start(), keyword.end()});
      kinds.add(keyword.group(1));
    }
    if (!marks.isEmpty()) {
      namePart = rest.substring(0, marks.get(0)[0]);
      for (int i = 0; i < marks.size(); i++) {
        int end = i + 1 < marks.size() ? marks.get(i + 1)[0] : rest.length();
        String value = rest.substring(marks.get(i)[1], end).strip();
        value = value.replaceFirst("^(?:address|number|is)\\s+", "").strip();
        if (kinds.get(i).equals("email")) {
          email = spokenEmail(value);
        } else {
          phone = spokenPhone(value);
        }
      }
    }

    namePart = namePart.replaceFirst("\\s+with$", "").strip();
    for (String filler : NAME_FILLERS) {
      if (namePart.startsWith(filler + " ")) {
        namePart = namePart.substring(filler.length()).strip();
      }
    }
    String[] names = namePart.isBlank() ? new String[0] : namePart.split(" ");
    if (names.length == 0) {
      return Optional.empty();
    }
    String lastName = capitalize(names[names.length - 1]);
    String firstName =
        String.join(
            " ", Arrays.stream(names, 0, names.length - 1).map(CommandParser::capitalize).toList());
    return Optional.of(new CreateContactCommand(firstName, lastName, email, phone));
  }

  /** "john dot smith at example dot com" becomes "john.smith@example.com". */
  static String spokenEmail(String value) {
    String v = " " + value.strip() + " ";
    if (!v.contains(" at ") && !v.contains("@") && v.contains(" and ")) {
      v = v.replaceFirst(" and ", " at "); // "at" is often heard as "and"
    }
    v = v.replace(" at ", "@").replace(" dot ", ".").replace(" underscore ", "_");
    v = v.replace(" dash ", "-").replace(" hyphen ", "-");
    StringBuilder out = new StringBuilder();
    for (String token : v.strip().split("\\s+")) {
      out.append(DIGITS.getOrDefault(token, token));
    }
    return out.toString();
  }

  /** "plus four nine one five one" becomes "+49151". Digits already present are kept. */
  static String spokenPhone(String value) {
    StringBuilder out = new StringBuilder();
    for (String token : value.strip().split("[\\s-]+")) {
      if (token.equals("plus")) {
        out.append('+');
      } else if (token.equals("double") || token.equals("triple")) {
        out.append(token.equals("double") ? "x2:" : "x3:");
      } else if (DIGITS.containsKey(token)) {
        out.append(DIGITS.get(token));
      } else if (token.matches("\\+?[0-9]+")) {
        out.append(token);
      }
    }
    // Expand "double five" / "triple seven".
    Matcher m = Pattern.compile("x([23]):(\\d)").matcher(out);
    StringBuilder expanded = new StringBuilder();
    while (m.find()) {
      m.appendReplacement(expanded, m.group(2).repeat(Integer.parseInt(m.group(1))));
    }
    m.appendTail(expanded);
    return expanded.toString();
  }

  private static String capitalize(String word) {
    if (word.isEmpty()) {
      return word;
    }
    return Character.toUpperCase(word.charAt(0)) + word.substring(1);
  }
}
