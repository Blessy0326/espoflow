package io.github.espoflow.voice;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;

/**
 * A chat-style web page for the agent, served by the JDK's built-in HTTP server.
 *
 * <ul>
 *   <li>{@code GET /} – the chat page
 *   <li>{@code POST /api/transcribe} – WAV audio in, {@code {"text": ...}} out
 *   <li>{@code POST /api/command} – the sentence as plain text in, the result out
 * </ul>
 *
 * <p>The page only fills the message box with the transcript. Nothing happens in EspoCRM until the
 * user reads it, edits it if needed and presses Enter.
 */
public final class WebServer {

  private static final int MAX_AUDIO_BYTES = 10 * 1024 * 1024;
  private static final int MAX_TEXT_BYTES = 4 * 1024;

  private final VoiceAgent.Options options;
  private final CommandParser parser = new CommandParser();
  private SpeechToText speech;
  private EspoBrowserAgent browser;

  WebServer(VoiceAgent.Options options) {
    this.options = options;
  }

  /** Starts the server on localhost and blocks. */
  void start() throws IOException {
    if (Files.isDirectory(options.model)) {
      speech = new SpeechToText(options.model);
    } else {
      System.out.println(
          "No Vosk model at " + options.model + ": the mic button is off, typing still works.");
    }
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", options.port), 0);
    server.createContext("/", this::page);
    server.createContext("/api/config", this::config);
    server.createContext("/api/transcribe", this::transcribe);
    server.createContext("/api/command", this::command);
    server.setExecutor(Executors.newFixedThreadPool(4));
    server.start();
    System.out.println("EspoFlow chat is running at http://localhost:" + options.port);
    System.out.println("Working on " + options.url + ". Press Ctrl+C to stop.");
    Runtime.getRuntime().addShutdownHook(new Thread(this::shutdown));
  }

  private void page(HttpExchange ex) throws IOException {
    String path = ex.getRequestURI().getPath();
    String file =
        switch (path) {
          case "/", "/index.html" -> "index.html";
          case "/app.js" -> "app.js";
          case "/style.css" -> "style.css";
          default -> null;
        };
    if (file == null || !ex.getRequestMethod().equals("GET")) {
      send(ex, 404, "text/plain", "Not found");
      return;
    }
    try (InputStream in = WebServer.class.getResourceAsStream("/web/" + file)) {
      if (in == null) {
        send(ex, 404, "text/plain", "Not found");
        return;
      }
      String type =
          file.endsWith(".js")
              ? "text/javascript"
              : file.endsWith(".css") ? "text/css" : "text/html";
      send(ex, 200, type + "; charset=utf-8", in.readAllBytes());
    }
  }

  private void config(HttpExchange ex) throws IOException {
    sendJson(ex, 200, Map.of("site", options.url, "speech", speech != null ? "on" : "off"));
  }

  private void transcribe(HttpExchange ex) throws IOException {
    if (!post(ex)) {
      return;
    }
    if (speech == null) {
      sendJson(ex, 503, Map.of("error", "Speech is off: no Vosk model found at " + options.model));
      return;
    }
    byte[] audio = readBody(ex, MAX_AUDIO_BYTES);
    if (audio == null) {
      sendJson(ex, 413, Map.of("error", "The recording is too long."));
      return;
    }
    try {
      String text;
      synchronized (speech) {
        text = speech.transcribe(audio);
      }
      sendJson(ex, 200, Map.of("text", text));
    } catch (IOException e) {
      sendJson(ex, 400, Map.of("error", e.getMessage()));
    }
  }

  private void command(HttpExchange ex) throws IOException {
    if (!post(ex)) {
      return;
    }
    byte[] body = readBody(ex, MAX_TEXT_BYTES);
    String text = body == null ? "" : new String(body, StandardCharsets.UTF_8).strip();
    Optional<CreateContactCommand> parsed = parser.parse(text);
    if (parsed.isEmpty()) {
      sendJson(
          ex,
          200,
          Map.of(
              "status",
              "not-understood",
              "message",
              "I can only create contacts for now. Try: \"Create a contact named Anna Taylor with"
                  + " email anna at gmail dot com\"."));
      return;
    }
    CreateContactCommand cmd = parsed.get();
    try {
      EspoBrowserAgent.CreatedRecord record;
      synchronized (this) {
        record = browser().createContact(cmd, false);
      }
      sendJson(
          ex,
          200,
          Map.of(
              "status", "created",
              "plan", cmd.describe(),
              "name", record.displayedName(),
              "url", record.url()));
    } catch (EspoBrowserAgent.DuplicateException | EspoBrowserAgent.ValidationException e) {
      sendJson(
          ex, 200, Map.of("status", "stopped", "plan", cmd.describe(), "message", e.getMessage()));
    } catch (RuntimeException e) {
      resetBrowser();
      sendJson(
          ex,
          500,
          Map.of(
              "status",
              "error",
              "plan",
              cmd.describe(),
              "message",
              "Something went wrong in the browser: " + firstLine(e.getMessage())));
    }
  }

  /** One shared browser, logged in once and reused for every command. */
  private EspoBrowserAgent browser() {
    if (browser == null) {
      browser = new EspoBrowserAgent(options.url, options.headed, options.slowMo);
      browser.login(options.username, options.password);
    }
    return browser;
  }

  private synchronized void resetBrowser() {
    if (browser != null) {
      try {
        browser.close();
      } catch (RuntimeException ignored) {
        // already broken
      }
      browser = null;
    }
  }

  private void shutdown() {
    resetBrowser();
    if (speech != null) {
      speech.close();
    }
  }

  private static boolean post(HttpExchange ex) throws IOException {
    if (!ex.getRequestMethod().equals("POST")) {
      send(ex, 405, "text/plain", "Use POST");
      return false;
    }
    return true;
  }

  private static byte[] readBody(HttpExchange ex, int limit) throws IOException {
    try (InputStream in = ex.getRequestBody()) {
      byte[] data = in.readNBytes(limit + 1);
      return data.length > limit ? null : data;
    }
  }

  private static String firstLine(String s) {
    if (s == null) {
      return "unknown error";
    }
    int nl = s.indexOf('\n');
    return (nl < 0 ? s : s.substring(0, nl)).strip();
  }

  private static void sendJson(HttpExchange ex, int status, Map<String, String> fields)
      throws IOException {
    StringBuilder sb = new StringBuilder("{");
    for (Map.Entry<String, String> e : fields.entrySet()) {
      if (sb.length() > 1) {
        sb.append(',');
      }
      sb.append(quote(e.getKey())).append(':').append(quote(e.getValue()));
    }
    sb.append('}');
    send(ex, status, "application/json; charset=utf-8", sb.toString());
  }

  static String quote(String s) {
    StringBuilder sb = new StringBuilder("\"");
    for (char c : s.toCharArray()) {
      switch (c) {
        case '"' -> sb.append("\\\"");
        case '\\' -> sb.append("\\\\");
        case '\n' -> sb.append("\\n");
        case '\r' -> sb.append("\\r");
        case '\t' -> sb.append("\\t");
        default -> {
          if (c < 0x20 || c == '<' || c == '>' || c == '&') {
            sb.append(String.format("\\u%04x", (int) c));
          } else {
            sb.append(c);
          }
        }
      }
    }
    return sb.append('"').toString();
  }

  private static void send(HttpExchange ex, int status, String type, String body)
      throws IOException {
    send(ex, status, type, body.getBytes(StandardCharsets.UTF_8));
  }

  private static void send(HttpExchange ex, int status, String type, byte[] body)
      throws IOException {
    ex.getResponseHeaders().set("Content-Type", type);
    ex.getResponseHeaders().set("Cache-Control", "no-store");
    ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
    ex.sendResponseHeaders(status, body.length);
    try (OutputStream out = ex.getResponseBody()) {
      out.write(body);
    }
  }
}
