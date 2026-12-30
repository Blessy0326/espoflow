package io.github.espoflow.voice;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;
import javax.sound.sampled.UnsupportedAudioFileException;
import org.vosk.LibVosk;
import org.vosk.LogLevel;
import org.vosk.Model;
import org.vosk.Recognizer;

/**
 * Offline speech-to-text with Vosk. Nothing leaves the machine and no account is needed.
 *
 * <p>Needs a Vosk model folder, such as {@code vosk-model-small-en-us-0.15} from
 * https://alphacephei.com/vosk/models.
 */
public final class SpeechToText implements AutoCloseable {

  static final float SAMPLE_RATE = 16_000f;
  private static final AudioFormat FORMAT = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
  private static final Pattern TEXT = Pattern.compile("\"text\"\\s*:\\s*\"([^\"]*)\"");

  private final Model model;

  public SpeechToText(Path modelDir) throws IOException {
    if (!Files.isDirectory(modelDir)) {
      throw new IOException(
          "Vosk model not found at "
              + modelDir
              + ". Download vosk-model-small-en-us-0.15 from https://alphacephei.com/vosk/models"
              + " and unzip it there, or pass --model <folder>.");
    }
    LibVosk.setLogLevel(LogLevel.WARNINGS);
    this.model = new Model(modelDir.toString());
  }

  /** Transcribes a WAV file. Other sample rates and stereo are converted to 16 kHz mono. */
  public String transcribe(Path wav) throws IOException {
    try (AudioInputStream original =
            AudioSystem.getAudioInputStream(new BufferedInputStream(Files.newInputStream(wav)));
        AudioInputStream pcm = toRecognizerFormat(original)) {
      return recognize(pcm);
    } catch (UnsupportedAudioFileException e) {
      throw new IOException("Unsupported audio file: " + wav + ". Use a WAV file.", e);
    }
  }

  /** Transcribes WAV audio held in memory, such as a recording uploaded from a web page. */
  public String transcribe(byte[] wav) throws IOException {
    try (AudioInputStream original =
            AudioSystem.getAudioInputStream(
                new BufferedInputStream(new java.io.ByteArrayInputStream(wav)));
        AudioInputStream pcm = toRecognizerFormat(original)) {
      return recognize(pcm);
    } catch (UnsupportedAudioFileException e) {
      throw new IOException("The recording is not a WAV file.", e);
    }
  }

  /**
   * Records from the default microphone until Enter is pressed, then transcribes it.
   *
   * @param console where Enter is read from; the whole line is consumed, so no stray characters
   *     (such as the {@code \n} of a Windows {@code \r\n}) are left for the next prompt
   */
  public String listen(java.io.BufferedReader console) throws IOException {
    TargetDataLine line;
    try {
      line = AudioSystem.getTargetDataLine(FORMAT);
      line.open(FORMAT);
    } catch (LineUnavailableException | IllegalArgumentException e) {
      throw new IOException("No microphone available: " + e.getMessage(), e);
    }
    ByteArrayOutputStream audio = new ByteArrayOutputStream();
    AtomicBoolean recording = new AtomicBoolean(true);
    Thread reader =
        new Thread(
            () -> {
              byte[] buffer = new byte[4096];
              while (recording.get()) {
                int n = line.read(buffer, 0, buffer.length);
                if (n > 0) {
                  audio.write(buffer, 0, n);
                }
              }
            },
            "mic-reader");
    line.start();
    reader.start();
    console.readLine();
    recording.set(false);
    line.stop();
    line.close();
    try {
      reader.join(1000);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    try (AudioInputStream pcm =
        new AudioInputStream(
            new java.io.ByteArrayInputStream(audio.toByteArray()),
            FORMAT,
            audio.size() / FORMAT.getFrameSize())) {
      return recognize(pcm);
    }
  }

  private String recognize(InputStream pcm) throws IOException {
    try (Recognizer recognizer = new Recognizer(model, SAMPLE_RATE)) {
      byte[] buffer = new byte[4096];
      StringBuilder text = new StringBuilder();
      int n;
      while ((n = pcm.read(buffer)) >= 0) {
        if (recognizer.acceptWaveForm(buffer, n)) {
          append(text, recognizer.getResult());
        }
      }
      append(text, recognizer.getFinalResult());
      return text.toString().strip();
    }
  }

  private static void append(StringBuilder text, String json) {
    Matcher m = TEXT.matcher(json);
    if (m.find() && !m.group(1).isBlank()) {
      text.append(' ').append(m.group(1));
    }
  }

  private static AudioInputStream toRecognizerFormat(AudioInputStream in) {
    AudioFormat src = in.getFormat();
    if (src.getEncoding() != AudioFormat.Encoding.PCM_SIGNED) {
      AudioFormat signed =
          new AudioFormat(
              AudioFormat.Encoding.PCM_SIGNED,
              src.getSampleRate(),
              16,
              src.getChannels(),
              src.getChannels() * 2,
              src.getSampleRate(),
              false);
      in = AudioSystem.getAudioInputStream(signed, in);
      src = in.getFormat();
    }
    if (src.matches(FORMAT)) {
      return in;
    }
    return AudioSystem.getAudioInputStream(FORMAT, in);
  }

  @Override
  public void close() {
    model.close();
  }
}
