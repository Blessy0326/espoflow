# EspoFlow Voice Agent

A small voice-driven agent that operates the EspoCRM web UI through a real browser. You say a command, and it creates the contact by clicking through the same screens a person would. It uses no EspoCRM API, so it works on any EspoCRM site, including the [public demo](https://demo.espocrm.com).

```
You:    "Create a contact named Lukas Becker with email lukas at example dot com
         and phone plus four nine one five one two two three four five six seven"
Heard:  "create a contact named lukas becker with email lukas at example dot com ..."
Plan:   Create contact Lukas Becker, email lukas@example.com, phone +491512234567
Done:   created contact "Lukas Becker"
        https://demo.espocrm.com/#Contact/view/9d7c69403d8d3c55e
```

## How it works

1. **Hear:** [Vosk](https://alphacephei.com/vosk/) turns speech into text, offline, on your machine. Input comes from the microphone or a WAV file.
2. **Understand:** `CommandParser` turns the sentence into a "create contact" command. It understands spoken forms such as "anna dot meyer at example dot com" and "plus four nine one five one".
3. **Act:** [Playwright for Java](https://playwright.dev/java/) opens Chrome, logs in, opens the Contact form, fills in the fields and clicks Save. If EspoCRM warns about a possible duplicate, the agent stops and saves nothing, unless you pass `--allow-duplicates`.
4. **Confirm:** it reads back the saved record's name and link. With `--screenshot`, it also saves a picture of the record.

Everything it uses is free and open source: Vosk (Apache 2.0), Playwright (Apache 2.0) and Java 21.

## Setup

1. Install Java 21, Maven and Google Chrome.
2. Download the small English Vosk model (about 40 MB), [`vosk-model-small-en-us-0.15`](https://alphacephei.com/vosk/models), and unzip it into a folder named `vosk-model` next to where you run the agent.
3. Build the agent:

   ```bash
   mvn -pl espoflow-voice -am package -DskipTests
   ```

## Run it

Speak into the microphone (press Enter when you finish speaking):

```bash
java -jar espoflow-voice/target/espoflow-voice.jar \
  --url https://demo.espocrm.com --user <demo user> --password <demo password> --headed
```

Other ways to give the command:

```bash
# A recorded WAV file
java -jar espoflow-voice/target/espoflow-voice.jar --wav command.wav

# Typed text, skipping speech (handy for testing the browser part)
java -jar espoflow-voice/target/espoflow-voice.jar --text "create a contact named anna meyer"
```

Against the local EspoCRM from the repo's `docker compose up -d`:

```bash
java -jar espoflow-voice/target/espoflow-voice.jar \
  --url http://localhost:8081 --user admin --password admin_password
```

| Option | Meaning |
| --- | --- |
| `--url` | EspoCRM site (env `ESPO_URL`, default `https://demo.espocrm.com`) |
| `--user`, `--password` | Login (env `ESPO_USER`, `ESPO_PASSWORD`); skipped if the site is already logged in |
| `--model` | Vosk model folder (env `VOSK_MODEL`, default `./vosk-model`) |
| `--wav`, `--text` | Use a WAV file or typed sentence instead of the microphone |
| `--yes` | Don't ask before saving |
| `--dry-run` | Only show what would be done |
| `--allow-duplicates` | Save even if EspoCRM finds a possible duplicate |
| `--headed`, `--slow-mo <ms>` | Show the browser, and slow it down for a live demo |
| `--screenshot <file>` | Save a picture of the created record |

The agent uses your installed Chrome. To use a different browser, set `ESPOFLOW_BROWSER_CHANNEL` (for example `msedge`, or `bundled` for Playwright's own Chromium).

## What it understands

Sentences that start with "create", "add" or "new" followed by "contact", then a name, then optionally an email and a phone number:

- "create a contact named john smith"
- "add new contact anna meyer with email anna dot meyer at example dot com"
- "new contact lukas becker phone plus four nine one five one double two three"

Anything else gets a short help message, and nothing happens in EspoCRM.
