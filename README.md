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

Tested on 2026-12-18 against the public demo, starting from a spoken command ([sample-command.wav](docs/sample-command.wav)):

```
Heard: "create a contact name grace kelly"
Plan:  Create contact Grace Kelly on https://demo.espocrm.com
Done:  created contact "Grace Kelly"
       https://demo.us.espocrm.com/#Contact/view/fd36b751b6e64bd60
```

![Contact created in the EspoCRM demo](docs/demo-contact-created.png)

## Chat web page

The agent also comes with a chat-style page, like ChatGPT or Claude. Start it with:

```bash
java -jar target/espoflow-voice.jar --serve
```

Then open http://localhost:8080 in your browser.

1. Press the microphone, say your command, and press it again when you're done. You can also just type.
2. The transcript appears in the message box. **Nothing is saved yet.** Read it and fix anything that was misheard.
3. Press **Enter**. The agent creates the contact in EspoCRM and replies with a link to it.

| Review the transcript | Contact created |
| --- | --- |
| ![Transcript waiting in the message box](docs/chat-review-transcript.png) | ![Reply with a link to the new contact](docs/chat-contact-created.png) |

`--serve` works with the same options as the command line, such as `--url`, `--user`, `--password`, `--model` and `--headed`. Add `--port 9090` to use another port. The page only listens on your own computer (localhost).

## How it works

1. **Hear:** [Vosk](https://alphacephei.com/vosk/) turns speech into text, offline, on your machine. Input comes from the microphone or a WAV file.
2. **Understand:** `CommandParser` turns the sentence into a "create contact" command. It understands spoken forms such as "anna dot meyer at example dot com" and "plus four nine one five one".
3. **Act:** [Playwright for Java](https://playwright.dev/java/) opens Chrome, logs in, opens the Contact form, fills in the fields and clicks Save. If EspoCRM warns about a possible duplicate, the agent stops and saves nothing, unless you pass `--allow-duplicates`.
4. **Confirm:** it reads back the saved record's name and link. With `--screenshot`, it also saves a picture of the record.

Everything it uses is free and open source: Vosk (Apache 2.0), Playwright (Apache 2.0) and Java 21.

## Setup

1. Install Java 21, Maven and Google Chrome.
2. Download a free English Vosk model from [alphacephei.com/vosk/models](https://alphacephei.com/vosk/models) and unzip it into a folder named `vosk-model` next to where you run the agent. `vosk-model-small-en-us-0.15` (40 MB) is quick to try; `vosk-model-en-us-0.22-lgraph` (128 MB) hears names and emails noticeably better.
3. Build the agent:

   ```bash
   mvn package -DskipTests
   ```

## Run it

Speak into the microphone (press Enter when you finish speaking). The public demo logs you in automatically, so no username or password is needed:

```bash
java -jar target/espoflow-voice.jar --headed --slow-mo 300
```

Try the included sample recording:

```bash
java -jar target/espoflow-voice.jar --wav docs/sample-command.wav
```

Other ways to give the command:

```bash
# A recorded WAV file
java -jar target/espoflow-voice.jar --wav command.wav

# Typed text, skipping speech (handy for testing the browser part)
java -jar target/espoflow-voice.jar --text "create a contact named anna meyer"
```

Against a local EspoCRM: `docker compose up -d` starts one at http://localhost:8081 (it takes about a minute the first time). Then:

```bash
java -jar target/espoflow-voice.jar \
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
| `--serve`, `--port <n>` | Start the chat web page instead (default port 8080) |

The agent uses your installed Chrome. To use a different browser, set `ESPOFLOW_BROWSER_CHANNEL` (for example `msedge`, or `bundled` for Playwright's own Chromium).

## What it understands

Sentences that start with "create", "add" or "new" followed by "contact", then a name, then optionally an email and a phone number:

- "create a contact named john smith"
- "add new contact anna meyer with email anna dot meyer at example dot com"
- "new contact lukas becker phone plus four nine one five one double two three"

Anything else gets a short help message, and nothing happens in EspoCRM.

Before saving, the agent shows what it heard and asks "Go ahead?". It saves only if you type `y`, so a misheard name can be cancelled. If EspoCRM rejects a value (for example an invalid phone number) or finds a possible duplicate, the agent stops and says why.

## Known limits

- Speech recognition sometimes mishears unusual names and spoken email addresses. The confirmation step catches these, and the larger model helps.
- It handles one workflow: creating a contact. Moving an opportunity to another stage would be the next one to add.

## Development

```bash
mvn verify                 # build and run the tests
mvn spotless:apply         # format the code
docker compose down -v     # stop the local EspoCRM and delete its data
```

CI starts a real EspoCRM in Docker and has the agent create a contact through its UI on every push.

## License

[Apache License 2.0](LICENSE). EspoCRM itself is licensed under AGPLv3; this project does not include any EspoCRM code.
