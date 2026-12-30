// EspoFlow chat page. Plain JavaScript, no build step.
(() => {
  const $ = (id) => document.getElementById(id);
  const chat = $("chat"), input = $("input"), form = $("composer"), micBtn = $("mic"),
        sendBtn = $("send"), hint = $("hint"), status = $("status"), welcome = $("welcome");
  const DEFAULT_HINT = "Enter to send · Shift+Enter for a new line";
  let busy = false;

  // ---------- page setup ----------
  fetch("/api/config").then((r) => r.json()).then((cfg) => {
    let host = cfg.site;
    try { host = new URL(cfg.site).host; } catch (_) { /* keep as is */ }
    status.textContent = "EspoCRM: " + host + (cfg.speech === "on" ? " · voice on" : " · voice off (no model)");
    if (cfg.speech !== "on") { micBtn.disabled = true; micBtn.title = "Voice is off: no Vosk model found"; }
  }).catch(() => { status.textContent = "Server not reachable"; });

  document.querySelectorAll(".example").forEach((b) =>
    b.addEventListener("click", () => { setInput(b.textContent); reviewMode(true); }));

  input.addEventListener("input", () => { autosize(); if (!input.value.trim()) reviewMode(false); });
  input.addEventListener("keydown", (e) => {
    if (e.key === "Enter" && !e.shiftKey && !e.isComposing) { e.preventDefault(); form.requestSubmit(); }
  });
  form.addEventListener("submit", (e) => { e.preventDefault(); send(); });
  micBtn.addEventListener("click", () => (recorder ? stopRecording() : startRecording()));

  function setInput(text) { input.value = text; autosize(); input.focus(); input.setSelectionRange(text.length, text.length); }
  function autosize() { input.style.height = "auto"; input.style.height = Math.min(input.scrollHeight, 200) + "px"; }
  function reviewMode(on) {
    form.classList.toggle("review", on);
    hint.classList.toggle("review", on);
    hint.textContent = on ? "Check the text and fix anything misheard. Press Enter to create the contact." : DEFAULT_HINT;
  }

  // ---------- messages ----------
  function addMessage(who) {
    if (welcome) welcome.remove();
    const row = document.createElement("div");
    row.className = "msg " + who;
    const bubble = document.createElement("div");
    bubble.className = "bubble";
    row.appendChild(bubble);
    chat.appendChild(row);
    chat.scrollTop = chat.scrollHeight;
    return bubble;
  }
  function line(parent, text, cls) {
    const el = document.createElement("div");
    if (cls) el.className = cls;
    el.textContent = text;
    parent.appendChild(el);
    return el;
  }
  function working(bubble, text) {
    bubble.textContent = "";
    const s = document.createElement("span"); s.className = "spinner"; bubble.appendChild(s);
    bubble.appendChild(document.createTextNode(text));
  }

  async function send() {
    const text = input.value.trim();
    if (!text || busy) return;
    busy = true; sendBtn.disabled = true; micBtn.disabled = true;
    reviewMode(false);
    line(addMessage("user"), text);
    setInput(""); input.blur();
    const bot = addMessage("bot");
    working(bot, "Working in EspoCRM…");
    try {
      const res = await fetch("/api/command", { method: "POST", headers: { "Content-Type": "text/plain; charset=utf-8" }, body: text });
      const data = await res.json();
      bot.textContent = "";
      if (data.plan) line(bot, data.plan, "plan");
      if (data.status === "created") {
        line(bot, "Created contact \u201c" + data.name + "\u201d", "ok");
        if (/^https?:\/\//.test(data.url)) {
          const a = document.createElement("a");
          a.href = data.url; a.target = "_blank"; a.rel = "noopener"; a.textContent = "Open in EspoCRM";
          bot.appendChild(a);
        }
      } else if (data.status === "not-understood") {
        line(bot, data.message);
      } else {
        line(bot, data.message || "Something went wrong.", "bad");
      }
    } catch (err) {
      bot.textContent = ""; line(bot, "Could not reach the EspoFlow server: " + err.message, "bad");
    } finally {
      busy = false; sendBtn.disabled = false; micBtn.disabled = status.textContent.includes("voice off");
      chat.scrollTop = chat.scrollHeight; input.focus();
    }
  }

  // ---------- microphone: record, turn into a 16 kHz WAV, transcribe ----------
  let recorder = null;

  async function startRecording() {
    if (busy) return;
    let stream;
    try {
      // Raw audio works best for speech recognition; browser noise suppression can blur words.
      stream = await navigator.mediaDevices.getUserMedia({ audio: { channelCount: 1, echoCancellation: false, noiseSuppression: false, autoGainControl: true } });
    } catch (err) {
      hint.textContent = "Microphone not available: " + err.message; return;
    }
    const ctx = new AudioContext();
    const source = ctx.createMediaStreamSource(stream);
    const processor = ctx.createScriptProcessor(4096, 1, 1);
    const chunks = [];
    let started = 0;
    reviewMode(false);
    hint.textContent = "Starting the microphone… wait a moment";
    micBtn.classList.add("recording"); micBtn.title = "Stop recording";
    // Only ask the user to speak once audio is really flowing, so the first word isn't cut off.
    processor.onaudioprocess = (e) => {
      chunks.push(new Float32Array(e.inputBuffer.getChannelData(0)));
      if (!started && chunks.length >= 3) started = Date.now();
    };
    source.connect(processor); processor.connect(ctx.destination);
    const timer = setInterval(() => {
      if (!started) return;
      const s = Math.floor((Date.now() - started) / 1000);
      hint.textContent = "\u25CF Listening, speak now… " + Math.floor(s / 60) + ":" + String(s % 60).padStart(2, "0") + " · press the mic again when you're done";
    }, 200);
    recorder = { stream, ctx, source, processor, chunks, timer };
  }

  async function stopRecording() {
    const r = recorder; recorder = null;
    hint.textContent = "Finishing…";
    await new Promise((ok) => setTimeout(ok, 400)); // keep the tail of the last word
    clearInterval(r.timer);
    r.processor.disconnect(); r.source.disconnect();
    r.stream.getTracks().forEach((t) => t.stop());
    const rate = r.ctx.sampleRate; await r.ctx.close();
    micBtn.classList.remove("recording"); micBtn.title = "Speak a command";
    hint.textContent = "Transcribing…"; micBtn.disabled = true; sendBtn.disabled = true;
    try {
      const wav = toWav(downsample(merge(r.chunks), rate, 16000), 16000);
      const res = await fetch("/api/transcribe", { method: "POST", headers: { "Content-Type": "audio/wav" }, body: wav });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || res.statusText);
      if (!data.text) { hint.textContent = "I didn't catch anything. Try again, a little closer to the mic."; addPlayback(wav); return; }
      setInput(data.text);
      reviewMode(true); // nothing is sent until the user presses Enter
      addPlayback(wav);
    } catch (err) {
      hint.textContent = "Could not transcribe: " + err.message;
    } finally {
      micBtn.disabled = false; sendBtn.disabled = false;
    }
  }

  // Lets the user hear exactly what the server received, to tell a mic problem from a model problem.
  let lastUrl = null;
  function addPlayback(wav) {
    if (lastUrl) URL.revokeObjectURL(lastUrl);
    lastUrl = URL.createObjectURL(wav);
    const b = document.createElement("button");
    b.type = "button"; b.className = "linkish"; b.textContent = "\u25B6 Play my recording";
    b.addEventListener("click", () => new Audio(lastUrl).play());
    hint.appendChild(document.createTextNode(" "));
    hint.appendChild(b);
  }

  function merge(chunks) {
    const out = new Float32Array(chunks.reduce((n, c) => n + c.length, 0));
    let o = 0; for (const c of chunks) { out.set(c, o); o += c.length; }
    return out;
  }
  function downsample(data, from, to) {
    if (from === to) return data;
    const ratio = from / to, out = new Float32Array(Math.floor(data.length / ratio));
    for (let i = 0; i < out.length; i++) {
      const start = Math.floor(i * ratio), end = Math.min(Math.floor((i + 1) * ratio), data.length);
      let sum = 0; for (let j = start; j < end; j++) sum += data[j];
      out[i] = sum / Math.max(1, end - start);
    }
    return out;
  }
  function toWav(samples, rate) {
    const buf = new ArrayBuffer(44 + samples.length * 2), v = new DataView(buf);
    const str = (o, s) => { for (let i = 0; i < s.length; i++) v.setUint8(o + i, s.charCodeAt(i)); };
    str(0, "RIFF"); v.setUint32(4, 36 + samples.length * 2, true); str(8, "WAVE");
    str(12, "fmt "); v.setUint32(16, 16, true); v.setUint16(20, 1, true); v.setUint16(22, 1, true);
    v.setUint32(24, rate, true); v.setUint32(28, rate * 2, true); v.setUint16(32, 2, true); v.setUint16(34, 16, true);
    str(36, "data"); v.setUint32(40, samples.length * 2, true);
    for (let i = 0; i < samples.length; i++) {
      const s = Math.max(-1, Math.min(1, samples[i]));
      v.setInt16(44 + i * 2, s < 0 ? s * 0x8000 : s * 0x7fff, true);
    }
    return new Blob([buf], { type: "audio/wav" });
  }
})();
