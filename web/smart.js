/* ============================================================
 * TinyASR Studio — Isolated SMART Features Module (web/smart.js)
 * Zero changes to WASM engine! Every feature has its own ON/OFF toggle.
 * ============================================================ */
(function () {
  const KEY = "tinyasr_smart_v1";
  const DEFAULTS = {
    autoDetect: false,
    voiceCmd: false,
    autoSummary: true,
    silenceCut: false,
    autoName: false,
    numFormat: false,
    bilingualSrt: false,
    ollama: false,
    ollamaModel: "",
    wifiSync: false,
    chapters: true,
    dialogue: true,
    hashtags: true,
    tts: true,
    pii: true,
    profanity: true,
    heatmap: true,
    backup: true,
    quoteCard: true,
    globalSearch: true,
    bannedWords: "",
    maskStyle: "***",
  };

  function loadCfg() {
    try { return { ...DEFAULTS, ...JSON.parse(localStorage.getItem(KEY) || "{}") }; }
    catch { return { ...DEFAULTS }; }
  }
  function saveCfg(c) {
    try { localStorage.setItem(KEY, JSON.stringify(c)); } catch {}
  }

  let cfg = loadCfg();

  // #1 Smart Device Benchmark -> Auto Best Settings (universal!)
  function runBenchmark() {
    const t0 = performance.now();
    let acc = 0.5;
    for (let i = 1; i <= 2500000; i++) {
      acc += Math.sin(i * 0.001) * 0.5;
    }
    const ms = Math.max(1, performance.now() - t0);
    const cores = navigator.hardwareConcurrency || 4;
    const mem = navigator.deviceMemory || 4;
    let threads, beam, lowCpu, tier;
    if (ms < 55 && cores >= 8 && mem >= 8) {
      threads = Math.min(8, Math.max(4, Math.floor(cores / 2)));
      beam = 4; lowCpu = false; tier = "High-Speed / Flagship";
    } else if (ms < 120 && cores >= 4) {
      threads = Math.min(4, Math.max(2, Math.floor(cores / 2)));
      beam = 4; lowCpu = false; tier = "Balanced / Mid-Range";
    } else {
      threads = Math.min(3, Math.max(1, Math.floor(cores / 2)));
      beam = 1; lowCpu = true; tier = "Power-Saver / Lite";
    }
    return { ms: Math.round(ms), cores, mem, threads, beam, lowCpu, tier, _keep: acc > -9e9 };
  }

  // #2 Smart Voice Commands (Hands-Free Dictation)
  function applyVoiceCommands(text) {
    if (!text) return text;
    let out = text
      .replace(/\s*(नया पैराग्राफ|new paragraph)\s*/gi, "\n\n")
      .replace(/\s*(नई लाइन|new line)\s*/gi, "\n")
      .replace(/\s*(पूर्ण विराम|full stop)\s*/gi, (m, g) => /पूर्ण/.test(g) ? "। " : ". ")
      .replace(/\s*(कॉमा|comma)\s*/gi, ", ")
      .replace(/\s*(प्रश्न चिह्न|question mark)\s*/gi, "? ");
    // Handle "अंडू" / "undo last" by removing the immediately preceding sentence
    out = out.replace(/[^.!?।\n]*[.!?।]?\s*(अंडू|undo last)\s*/gi, "");
    return out.replace(/[ \t]{2,}/g, " ").trim();
  }

  // #3 Smart Auto-Summary & Key Points Extractor (100% offline!)
  function extractSummary(text) {
    const clean = (text || "").trim();
    if (!clean) return { bullets: [], actions: [], numbers: [], raw: "(Empty transcript)" };
    const sents = clean.split(/(?<=[.!?।])\s+|\n+/).map(s => s.trim()).filter(s => s.length > 8);
    const stop = new Set(["the","is","and","to","of","a","in","that","it","for","on","with","as","this","के","का","की","है","हैं","में","से","को","पर","और","यह","वह","एक","तो","भी","नहीं","था","थे","थी","कर","हो","रहा","रही","हूँ","है."]);
    const freq = {};
    for (const w of clean.toLowerCase().split(/\s+/)) {
      const k = w.replace(/[.,!?।;:"'()]/g, "");
      if (k.length < 3 || stop.has(k)) continue;
      freq[k] = (freq[k] || 0) + 1;
    }
    const scored = sents.map((s, idx) => {
      let sc = idx === 0 ? 1.5 : 0;
      for (const w of s.toLowerCase().split(/\s+/)) {
        const k = w.replace(/[.,!?।;:"'()]/g, "");
        sc += (freq[k] || 0);
      }
      if (/\d/.test(s)) sc += 2;
      return { s, sc, idx };
    });
    const bullets = scored.sort((a, b) => b.sc - a.sc).slice(0, 5).sort((a, b) => a.idx - b.idx).map(x => x.s);
    const actionRe = /(करना|करेंगे|भेज|देख|call|send|check|need|must|tomorrow|कल|आज|please|inform|submit|बताना)/i;
    const actions = sents.filter(s => actionRe.test(s)).slice(0, 5);
    const numbers = [...new Set(clean.match(/\b\d+(?:[:.,/-]\d+)*%?\b/g) || [])].slice(0, 12);
    const raw = [
      "📌 Summary (Top Key Points):",
      ...bullets.map(b => "• " + b),
      ...(actions.length ? ["", "✅ Action Items:", ...actions.map(a => "- " + a)] : []),
      ...(numbers.length ? ["", "🔢 Numbers / Times: " + numbers.join(", ")] : []),
    ].join("\n");
    return { bullets, actions, numbers, raw };
  }

  // #5 Smart Auto-Naming (Transcript -> Clean File Name)
  function suggestFilename(text, ext = "txt") {
    const clean = (text || "").trim();
    if (!clean) return `tinyasr-${Date.now()}.${ext}`;
    const stop = new Set(["the","is","and","to","of","a","in","that","it","क्या","कर","रहा","है","हैं","मैं","तू","तो","नहीं","हाँ","के","का","की","से","में","को","पर","और","यह","वह","एक"]);
    const picked = clean.split(/\s+/)
      .map(w => w.replace(/[.,!?।;:"'()<>\\/|?*]+/g, "").trim())
      .filter(w => w.length >= 2 && !stop.has(w.toLowerCase()))
      .slice(0, 4);
    const stem = (picked.join("_") || "TinyASR_Note").slice(0, 42);
    return `${stem}.${ext}`;
  }

  // #6 Smart Numbers, Times & URL Formatter
  function formatNumbersUrls(text) {
    if (!text) return text;
    const numMap = [
      [/पचहत्तर\s*(परसेंट|प्रतिशत|%)/gi, "75%"],
      [/पचास\s*(परसेंट|प्रतिशत|%)/gi, "50%"],
      [/सत्तर\s*(परसेंट|प्रतिशत|%)/gi, "70%"],
      [/सौ\s*(परसेंट|प्रतिशत|%)/gi, "100%"],
      [/साढ़े\s*एक\s*बजे/gi, "1:30"], [/साढ़े\s*दो\s*बजे/gi, "2:30"],
      [/साढ़े\s*तीन\s*बजे/gi, "3:30"], [/साढ़े\s*चार\s*बजे/gi, "4:30"],
      [/साढ़े\s*पाँच\s*बजे|साढ़े\s*पांच\s*बजे/gi, "5:30"], [/साढ़े\s*छह\s*बजे/gi, "6:30"],
      [/साढ़े\s*सात\s*बजे/gi, "7:30"], [/साढ़े\s*आठ\s*बजे/gi, "8:30"],
      [/साढ़े\s*नौ\s*बजे/gi, "9:30"], [/साढ़े\s*दस\s*बजे/gi, "10:30"],
      [/डेढ़/gi, "1.5"], [/ढाई/gi, "2.5"],
      [/(\d+)\s*(परसेंट|प्रतिशत|percent)/gi, "$1%"],
      [/\s+डॉट\s+कॉम(?=$|[\s.,!?।;:"'()[\]{}<>])/gi, ".com"], [/\s+dot\s+com\b/gi, ".com"],
      [/\s+डॉट\s+इन(?=$|[\s.,!?।;:"'()[\]{}<>])/gi, ".in"], [/\s+dot\s+in\b/gi, ".in"],
      [/\s+डॉट\s+ओआरजी(?=$|[\s.,!?।;:"'()[\]{}<>])/gi, ".org"], [/\s+dot\s+org\b/gi, ".org"],
      [/व्हाट्सएप/gi, "WhatsApp"], [/इंस्टाग्राम/gi, "Instagram"], [/यूट्यूब/gi, "YouTube"],
    ];
    let out = text;
    for (const [re, rep] of numMap) out = out.replace(re, rep);
    return out;
  }

  // #7 Smart Bilingual Dual-Line .SRT (Devanagari + Roman Hinglish)
  function buildBilingualSrt(words, devanagariToRomanFn, groupSegsFn, fmtTimeFn) {
    const segs = groupSegsFn(words);
    return segs.map((seg, i) => {
      const line1 = seg.words.map((w, idx) => (idx && !w.join ? " " : "") + w.text).join("").trim();
      const line2 = devanagariToRomanFn(line1);
      const body = line1 === line2 ? line1 : `${line1}\n${line2}`;
      return `${i + 1}\n${fmtTimeFn(seg.start, ",")} --> ${fmtTimeFn(seg.end, ",")}\n${body}\n`;
    }).join("\n");
  }

  // #11 Smart Chapter Generator (YouTube Timestamps!)
  function generateChapters(words, fmtTimeFn) {
    const clean = (words || []).filter(w => w.text !== "\n" && w.text !== "\n\n");
    if (!clean.length) return "00:00 Intro";
    const stop = new Set(["the","is","and","to","of","a","in","that","it","for","क्या","कर","रहा","है","हैं","में","से","को","पर","और","यह","वह","एक","तो","भी","नहीं","था","थे","थी","हो"]);
    const chapters = [];
    let bucket = [];
    let startSec = clean[0].start || 0;
    let lastEnd = startSec;
    function flush() {
      if (!bucket.length) return;
      const freq = {};
      for (const w of bucket) {
        const k = w.text.toLowerCase().replace(/[.,!?।;:"'()]/g, "");
        if (k.length < 3 || stop.has(k)) continue;
        freq[k] = (freq[k] || 0) + 1;
      }
      const top = Object.entries(freq).sort((a, b) => b[1] - a[1]).slice(0, 3).map(([k]) => k);
      const label = chapters.length === 0 ? "Intro" : (top.join(" ") || "Topic");
      const mmss = fmtTimeFn(startSec, ".").slice(3, 8);
      chapters.push(`${mmss} ${label.charAt(0).toUpperCase() + label.slice(1)}`);
      bucket = [];
    }
    for (const w of clean) {
      const gap = (w.start || 0) - lastEnd;
      if (bucket.length >= 25 && (gap >= 1.8 || ((w.start || 0) - startSec) >= 55)) {
        flush();
        startSec = w.start || 0;
      }
      bucket.push(w);
      lastEnd = w.end || w.start || lastEnd;
    }
    flush();
    return chapters.join("\n");
  }

  // #12 Smart Speaker Turns / Dialogue Formatter (Heuristic)
  function formatSpeakerTurns(words) {
    const clean = (words || []).filter(w => w.text !== "\n" && w.text !== "\n\n");
    if (!clean.length) return "";
    let spk = "A";
    let lastEnd = clean[0].start || 0;
    let lines = [];
    let cur = [];
    function flush() {
      if (!cur.length) return;
      lines.push(`Speaker ${spk}: ${cur.join(" ").replace(/\s+([.,!?।])/g, "$1")}`);
      cur = [];
      spk = spk === "A" ? "B" : "A";
    }
    for (const w of clean) {
      const gap = (w.start || 0) - lastEnd;
      if (cur.length >= 3 && gap >= 1.2) flush();
      cur.push(w.text);
      if (/[?？]$/.test(w.text) && cur.length >= 3) flush();
      lastEnd = w.end || w.start || lastEnd;
    }
    flush();
    return lines.join("\n\n");
  }

  // #13 Smart SEO Tags / Hashtags Generator
  function generateHashtags(text) {
    const stop = new Set(["the","is","and","to","of","a","in","that","it","for","with","this","have","from","not","are","was","you","your","के","का","की","है","हैं","में","से","को","पर","और","यह","वह","एक","तो","भी","नहीं","था","थे","थी","कर","हो","रहा","रही","क्या","मैं","तुम","आप","हम","करें","करना"]);
    const freq = {};
    for (const w of (text || "").split(/\s+/)) {
      const k = w.replace(/[.,!?।;:"'()<>\\/|?*]+/g, "").trim();
      const lk = k.toLowerCase();
      if (k.length < 3 || stop.has(lk) || /^\d+$/.test(k)) continue;
      freq[k] = (freq[k] || 0) + 1;
    }
    const tags = Object.entries(freq).sort((a, b) => b[1] - a[1]).slice(0, 12).map(([k]) => "#" + k.replace(/\s+/g, ""));
    return tags.length ? tags.join(" ") : "#TinyASR #Hindi #English";
  }

  // #14 Smart Read-Aloud (Offline Browser TTS)
  let _ttsActive = false;
  function speakText(text, langHint = "hi-IN", onDone) {
    if (!("speechSynthesis" in window)) return false;
    window.speechSynthesis.cancel();
    if (!text || !text.trim()) return false;
    const u = new SpeechSynthesisUtterance(text.trim().slice(0, 4000));
    u.lang = langHint;
    u.rate = 1.0;
    u.onend = () => { _ttsActive = false; onDone?.(); };
    u.onerror = () => { _ttsActive = false; onDone?.(); };
    _ttsActive = true;
    window.speechSynthesis.speak(u);
    return true;
  }
  function stopSpeak() {
    if ("speechSynthesis" in window) window.speechSynthesis.cancel();
    _ttsActive = false;
  }

  // #15 Smart PII / Privacy Redactor (Phones, Emails, OTPs, 12-digit IDs)
  function redactPII(text) {
    if (!text) return text;
    return text
      .replace(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g, m => m[0] + "***@" + m.split("@")[1])
      .replace(/\b(\+?91[-\s]?)?([6-9]\d)\d{6}(\d{2})\b/g, "$1$2XXXXXX$3")
      .replace(/\b\d{4}[-\s]?\d{4}[-\s]?\d{4}\b/g, "XXXX-XXXX-XXXX")
      .replace(/\b(?:otp|pin|code|password)\s*[:=-]?\s*\d{4,6}\b/gi, "[REDACTED]");
  }

  // #16 Smart Profanity / Abuse Masking (YouTube-Safe Mode)
  const DEFAULT_BANNED = ["fuck","shit","bitch","asshole","bastard","chutiya","madarchod","bhenchod","bc","mc","gandu","harami","saala","kamina"];
  function maskProfanity(text, customCsv = "", mask = "***") {
    if (!text) return text;
    const extra = (customCsv || "").split(",").map(s => s.trim()).filter(Boolean);
    const all = [...new Set([...DEFAULT_BANNED, ...extra])];
    let out = text;
    for (const w of all) {
      const esc = w.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
      const re = new RegExp(`(^|[^\\p{L}\\p{N}_])(${esc})(?=$|[^\\p{L}\\p{N}_])`, "giu");
      out = out.replace(re, `$1${mask || "***"}`);
    }
    return out;
  }

  // #17 Smart Script Ratio & Language Heatmap Segments
  function computeScriptHeatmap(text, bins = 18) {
    const clean = (text || "").trim();
    if (!clean) return [];
    const step = Math.max(1, Math.ceil(clean.length / bins));
    const out = [];
    for (let i = 0; i < clean.length; i += step) {
      const s = clean.slice(i, i + step);
      let hi = 0, en = 0;
      for (const ch of s) {
        if (/[\u0900-\u097F]/.test(ch)) hi++;
        else if (/[A-Za-z]/.test(ch)) en++;
      }
      const tot = hi + en;
      const type = !tot ? "idle" : hi / tot > 0.7 ? "hi" : en / tot > 0.7 ? "en" : "mix";
      out.push({ type, hi, en, snippet: s.slice(0, 32) });
    }
    return out;
  }

  // #19 Smart Quote Card / WhatsApp Status Poster (.PNG via HTML5 Canvas)
  function renderQuoteCardDataUrl(quoteText, subtitle = "TinyASR Studio • Offline HI/EN") {
    const W = 1080, H = 1080;
    const c = document.createElement("canvas");
    c.width = W; c.height = H;
    const ctx = c.getContext("2d");
    const bg = ctx.createLinearGradient(0, 0, W, H);
    bg.addColorStop(0, "#020617"); bg.addColorStop(0.5, "#052e2b"); bg.addColorStop(1, "#1e1033");
    ctx.fillStyle = bg; ctx.fillRect(0, 0, W, H);
    // Decorative silk glow lines
    ctx.strokeStyle = "rgba(94,252,160,0.22)"; ctx.lineWidth = 2.2;
    for (let i = 0; i < 14; i++) {
      ctx.beginPath();
      for (let x = 0; x <= W; x += 24) {
        const y = 760 - x * 0.42 + Math.sin(x * 0.006 + i * 0.14) * 90 + (i - 7) * 18;
        if (x === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
      }
      ctx.stroke();
    }
    // Glass card
    ctx.fillStyle = "rgba(255,255,255,0.08)";
    ctx.strokeStyle = "rgba(255,255,255,0.28)";
    ctx.lineWidth = 3;
    ctx.beginPath();
    if (typeof ctx.roundRect === "function") ctx.roundRect(90, 140, W - 180, H - 280, 44);
    else ctx.rect(90, 140, W - 180, H - 280);
    ctx.fill(); ctx.stroke();
    // Quote text wrapping
    ctx.fillStyle = "#38BDF8"; ctx.font = "bold 76px sans-serif";
    ctx.fillText("“", 145, 250);
    ctx.fillStyle = "#F8FAFC"; ctx.font = "600 42px 'Noto Sans Devanagari', Inter, sans-serif";
    const words = (quoteText || "").trim().slice(0, 320).split(/\s+/);
    let line = "", y = 340, maxW = W - 300;
    for (const w of words) {
      const test = line ? `${line} ${w}` : w;
      if (ctx.measureText(test).width > maxW && line) {
        ctx.fillText(line, 150, y); line = w; y += 64;
        if (y > 820) break;
      } else line = test;
    }
    if (line && y <= 830) ctx.fillText(line, 150, y);
    ctx.fillStyle = "#34D399"; ctx.font = "bold 28px Inter, sans-serif";
    ctx.fillText(subtitle, 150, H - 185);
    return c.toDataURL("image/png");
  }

  window.TinySmart = {
    get cfg() { return cfg; },
    get speaking() { return _ttsActive; },
    setFlag(k, v) { cfg[k] = v; saveCfg(cfg); },
    reset() { cfg = { ...DEFAULTS }; saveCfg(cfg); },
    runBenchmark,
    applyVoiceCommands,
    extractSummary,
    suggestFilename,
    formatNumbersUrls,
    buildBilingualSrt,
    generateChapters,
    formatSpeakerTurns,
    generateHashtags,
    speakText,
    stopSpeak,
    redactPII,
    maskProfanity,
    computeScriptHeatmap,
    renderQuoteCardDataUrl,
    async silenceCut(file) {
      const fd = new FormData();
      fd.append("audio", file, file.name);
      const r = await fetch("/api/silence-cut", { method: "POST", body: fd });
      if (!r.ok) { let m = "Silence cut failed"; try { m = (await r.json()).error || m; } catch {} throw new Error(m); }
      return r.blob();
    },
    async checkOllama() {
      const r = await fetch("/api/ollama", { cache: "no-store" });
      return r.json();
    },
    async proofreadOllama(text, model) {
      const r = await fetch("/api/ollama", {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ text, model }),
      });
      const d = await r.json();
      if (!r.ok || !d.ok) throw new Error(d.error || "Ollama proofread failed");
      return d.text;
    },
    async getLanInfo() { return (await fetch("/api/lan-info", { cache: "no-store" })).json(); },
    async getSyncInbox() { return (await fetch("/api/sync-inbox", { cache: "no-store" })).json(); },
    async clearSyncInbox() { return (await fetch("/api/sync-inbox", { method: "DELETE" })).json(); },
  };
})();
