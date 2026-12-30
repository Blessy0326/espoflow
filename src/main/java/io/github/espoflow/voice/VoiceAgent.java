package io.github.espoflow.voice;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Command-line voice agent: listen, understand, act in the EspoCRM UI, confirm.
 *
 * <pre>
 * java -jar espoflow-voice.jar                         # speak into the microphone
 * java -jar espoflow-voice.jar --wav command.wav       # use a recorded command
 * java -jar espoflow-voice.jar --text "create contact john smith"   # skip speech
 * java -jar espoflow-voice.jar --serve               # chat web page on localhost:8080
 * </pre>
 */
public final class VoiceAgent {

  /** One shared reader for the keyboard, so prompts never see input meant for another prompt. */
  private static final java.io.BufferedReader CONSOLE =
      new java.io.BufferedReader(
          new java.io.InputStreamReader(System.in, java.nio.charset.StandardCharsets.UTF_8));

  private VoiceAgent() {}

  public static void main(String[] args) throws Exception {
    Options o = Options.parse(args);
    if (o.help) {
      System.out.println(Options.USAGE);
      return;
    }
    if (o.serve) {
      new WebServer(o).start();
      return;
    }

    // 1. Hear
    String heard;
    try {
      heard = hear(o);
    } catch (IOException e) {
      System.err.println("Could not hear the command: " + e.getMessage());
      System.exit(1);
      return;
    }
    System.out.println("Heard: \"" + heard + "\"");

    // 2. Understand
    Optional<CreateContactCommand> command = new CommandParser().parse(heard);
    if (command.isEmpty()) {
      System.out.println(
          "Sorry, I only know how to create contacts. Try: \"create a contact named John Smith"
              + " with email john at example dot com\".");
      System.exit(2);
    }
    System.out.println("Plan:  " + command.get().describe() + " on " + o.url);
    if (o.dryRun) {
      return;
    }
    if (!o.yes && !confirm()) {
      System.out.println("Cancelled.");
      return;
    }

    // 3. Act in the browser
    try (EspoBrowserAgent agent = new EspoBrowserAgent(o.url, o.headed, o.slowMo)) {
      agent.login(o.username, o.password);
      EspoBrowserAgent.CreatedRecord record;
      try {
        record = agent.createContact(command.get(), o.allowDuplicates);
      } catch (EspoBrowserAgent.ValidationException e) {
        System.out.println("Stopped: " + e.getMessage());
        System.exit(3);
        return;
      } catch (EspoBrowserAgent.DuplicateException e) {
        System.out.println("Stopped: " + e.getMessage());
        System.out.println("         Run again with --allow-duplicates to create it anyway.");
        System.exit(3);
        return;
      }
      if (o.screenshot != null) {
        agent.screenshot(o.screenshot);
      }
      // 4. Confirm
      System.out.println("Done:  created contact \"" + record.displayedName() + "\"");
      System.out.println("       " + record.url());
    }
  }

  private static String hear(Options o) throws IOException {
    if (o.text != null) {
      return o.text;
    }
    try (SpeechToText stt = new SpeechToText(o.model)) {
      if (o.wav != null) {
        return stt.transcribe(o.wav);
      }
      System.out.println("Listening... say your command, then press Enter.");
      return stt.listen(CONSOLE);
    }
  }

  /** Asks before saving. Only an explicit "y" or "yes" goes ahead; anything else cancels. */
  static boolean confirm() throws IOException {
    while (true) {
      System.out.print("Go ahead? Type y or n, then Enter: ");
      System.out.flush();
      String line = CONSOLE.readLine();
      if (line == null) {
        return false;
      }
      String answer = line.strip().toLowerCase(java.util.Locale.ROOT);
      if (answer.equals("y") || answer.equals("yes")) {
        return true;
      }
      if (answer.equals("n") || answer.equals("no")) {
        return false;
      }
    }
  }

  /** Command-line options; each one can also come from an environment variable. */
  static final class Options {
    static final String USAGE =
        """
        Usage: java -jar espoflow-voice.jar [options]

          --serve              Start the chat web page instead (http://localhost:8080)
          --port <n>           Port for --serve (default 8080)
          --url <url>          EspoCRM site (env ESPO_URL, default https://demo.espocrm.com)
          --user <name>        Username (env ESPO_USER)
          --password <pw>      Password (env ESPO_PASSWORD)
          --model <folder>     Vosk model folder (env VOSK_MODEL, default ./vosk-model)
          --wav <file>         Transcribe this WAV file instead of the microphone
          --text "<command>"   Skip speech and use this sentence
          --yes                Don't ask before saving
          --allow-duplicates   Create the contact even if EspoCRM finds a possible duplicate
          --dry-run            Only show what would be done
          --headed             Show the browser window
          --slow-mo <ms>       Slow down browser actions, for demos
          --screenshot <file>  Save a screenshot of the created record
        """;

    String url = env("ESPO_URL", "https://demo.espocrm.com");
    String username = env("ESPO_USER", "");
    String password = env("ESPO_PASSWORD", "");
    Path model = Path.of(env("VOSK_MODEL", "vosk-model"));
    Path wav;
    Path screenshot;
    String text;
    boolean yes;
    boolean allowDuplicates;
    boolean dryRun;
    boolean headed;
    boolean help;
    boolean serve;
    int port = 8080;
    double slowMo;

    static Options parse(String[] args) {
      Options o = new Options();
      List<String> a = new ArrayList<>(List.of(args));
      for (int i = 0; i < a.size(); i++) {
        String arg = a.get(i);
        switch (arg) {
          case "--url" -> o.url = a.get(++i);
          case "--user" -> o.username = a.get(++i);
          case "--password" -> o.password = a.get(++i);
          case "--model" -> o.model = Path.of(a.get(++i));
          case "--wav" -> o.wav = Path.of(a.get(++i));
          case "--text" -> o.text = a.get(++i);
          case "--screenshot" -> o.screenshot = Path.of(a.get(++i));
          case "--slow-mo" -> o.slowMo = Double.parseDouble(a.get(++i));
          case "--yes", "-y" -> o.yes = true;
          case "--dry-run" -> o.dryRun = true;
          case "--allow-duplicates" -> o.allowDuplicates = true;
          case "--headed" -> o.headed = true;
          case "--help", "-h" -> o.help = true;
          case "--serve" -> o.serve = true;
          case "--port" -> o.port = Integer.parseInt(a.get(++i));
          default -> throw new IllegalArgumentException("Unknown option: " + arg + "\n" + USAGE);
        }
      }
      if (o.wav != null && !Files.exists(o.wav)) {
        throw new IllegalArgumentException("No such file: " + o.wav);
      }
      return o;
    }

    private static String env(String name, String fallback) {
      String v = System.getenv(name);
      return v == null || v.isBlank() ? fallback : v;
    }
  }
}
