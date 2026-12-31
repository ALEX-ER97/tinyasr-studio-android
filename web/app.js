/* =========================================================================
   TinyASR Studio v2 — Full Feature Controller (Hindi & English On-Device)
   - Multi-thread diagnostics & speed boost
   - Clickable real audio waveform timeline
   - Custom Liquid Glass Audio/Video Player (0.5x-2x, -5s/+5s, Loop, Vol)
   - One-click Re-run & Quick Beam Toggle (B1/B4)
   - Search Prev/Next Jump + Find & Replace + Undo/Redo
   - Enhanced Segments (inline edit, play line, copy line) + SRT controls
   - Context Biasing Saved Profiles
   - Smart Cleanup (Remove Fillers, Fix Spacing/Cap, । ↔ .)
   - Burn-in Subtitles MP4 Export (via local FFmpeg /api/burn-subs)
   - .TXT / .SRT / .VTT / .LRC / .MD / .JSON / .ZIP + Copy Mode Dropdown
   - Live Caption / Teleprompter Fullscreen + OBS Chroma Mode
   - Transcript Insights & Stats Popup (WPM, Speaking/Silence, Top Words)
   - J/K/L Review Shortcuts, Auto-Save Draft, Silence Auto-Pause
   - Devanagari → Roman Hinglish Converter (अ ↔ A)
   - Batch Queue per-file language override, progress bar, Retry, Merge, ZIP
   ========================================================================= */

"use strict";

const $ = id => document.getElementById(id);
const esc = s => String(s).replace(/[&<>"]/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]));

const MODEL_BASE = "/models/";
const PACKS = {
  hi: { file: "hi-mr-ur.tzf", label: "Hindi Pack", langs: ["hi", "hi-Deva"], mb: 30.37 },
  en: { file: "en-ru-uk.tzf", label: "English Pack", langs: ["en"], mb: 31.85 },
};
const MODEL_OF_LANG = { hi: "hi", "hi-Deva": "hi", en: "en" };
const LANG_LABEL = { hi: "हिन्दी + EN (hi)", "hi-Deva": "शुद्ध देवनागरी (hi-Deva)", en: "English (en)" };

const STORAGE_SETTINGS = "tinyasr_studio_settings_v5";
const STORAGE_HISTORY = "tinyasr_studio_history_v1";
const STORAGE_PROFILES = "tinyasr_studio_ctx_profiles_v1";
const STORAGE_DRAFT = "tinyasr_studio_draft_v1";
const STORAGE_LAST_LANG = "tinyasr_studio_last_lang";

const DEFAULT_SETTINGS = {
  langMode: "auto",
  autoHiScript: "hi",
  beam: 4,
  threads: Math.max(1, Math.min(4, Math.floor((navigator.hardwareConcurrency || 4) / 2))),
  lowCpu: false,
  relaxed: true,
  tinypar: true,
  ffmpeg: true,
  cleanAudio: false,
  showTelemetry: true,
  preload: false,
  srtChars: 42,
  srtDur: 5,
  burnSize: 22,
  burnMargin: 28,
  burnColor: "#ffffff",
  burnBox: "outline",
  burnPos: "bottom",
  burnFont: "Noto Sans Devanagari",
  customFillers: "",
  ctxTitle: "",
  ctxDesc: "",
  ctxCaption: "",
  ctxScore: 1.5,
  micDevice: "",
  silencePause: false,
  autoDraft: true,
  rawMic: true,
  echo: false,
  noise: false,
  agc: false,
  lidMinP: 65,
  vadFloor: -55,
  autoScroll: true,
  themeMode: "dark",
  themePreset: "emerald",
  blur: 11,
  opacity: 8,
  fontSize: 18,
  orbs: true,
};

const LID_AT = [[1, 0.85], [2, 0.72], [5, 0.6], [10, 0.58], [20, 0.55]];

// -------------------- State --------------------
let settings = loadSettings();
let serverInfo = null;
let worker = null;
let lidWorker = null;
let lidLangs = null;
let lidSeq = 0;
const lidWait = {};
let ready = false;
let activeThreads = 1;
let relaxedActive = false;
let engineVersion = 0;
let lastDiag = { coi: false, sab: false, cores: navigator.hardwareConcurrency || 1, threads: 1, relaxed: false, mtError: null };

const loaded = {};
const loading = {};

let recording = null;
let recAudio = [];
let lastWavBlob = null;
let lastFileObj = null;     // original File object (for Burn-in MP4!)
let lastAudioPcm = null;    // Float32Array at 16 kHz (for Re-run & waveform!)
let lastAudioPeaks = null;  // downsampled waveform peaks for fast canvas rendering
let fileMode = false;
let busyFlag = false;
let silenceSince = 0;
let autoPausedBySilence = false;

// Transcript State
let paras = [[]];
let paraSrc = [null];
let openW = [];
let tail = [];
let transcriptView = "paragraph";
let showInlineTimes = false;
let romanizeMode = false;
let lastSpeedRtf = null;
let lastLangUsed = null;
let lastDurationSec = 0;
let lastDecodeSec = 0;
let lastAsrSec = 0;
let jobStartPerf = 0;
let jobTimerId = null;
let lastAudioSecForJob = 0;
let lastMicDb = -99;
let batchStartPerf = 0;
let editedText = null;
let editUndo = [];
let editRedo = [];
let searchQuery = "";
let searchMatchIdx = 0;
let followScroll = true;

// Batch State
let batchItems = [];
let batchRunning = false;
let batchJobSeq = 0;
const batchResolvers = {};
const expandedBatchIds = new Set();
let openedBatchId = null;
let batchSearchQuery = "";
let batchFilter = "all";
let bookmarks = [];
let compareSnapA = null;
const BATCH_SESSION_KEY = "tinyasr_batch_session_v1";
const DICT_KEY = "tinyasr_dictionary_v1";

function loadDictionary() {
  try { return JSON.parse(localStorage.getItem(DICT_KEY) || "[]"); } catch { return []; }
}
function saveDictionary(list) {
  try { localStorage.setItem(DICT_KEY, JSON.stringify(list)); } catch {}
}
function applyDictionaryRules(text) {
  const rules = loadDictionary();
  let out = text;
  for (const r of rules) {
    if (!r.from) continue;
    try {
      const re = new RegExp(r.from.replace(/[.*+?^${}()|[\]\\]/g, "\\$&"), "gi");
      out = out.replace(re, r.to || "");
    } catch {}
  }
  return out;
}
function renderDictionaryRules() {
  const list = loadDictionary();
  const box = $("dictRulesList");
  if (!box) return;
  if (!list.length) { box.innerHTML = `<div style="font-size:11px;color:var(--text-3);">No dictionary rules yet. Add e.g. <code>death node</code> → <code>Death Note</code>.</div>`; return; }
  box.innerHTML = list.map((r, i) => `<div class="dict-rule-row"><span><strong>${esc(r.from)}</strong> → ${esc(r.to)}</span><button class="btn btn-sm btn-danger" onclick="window._delDictRule(${i})">✕</button></div>`).join("");
}
window._delDictRule = i => { const l = loadDictionary(); l.splice(i, 1); saveDictionary(l); renderDictionaryRules(); };

function autoCapitalizeText(text) {
  return text.replace(/(^\s*[a-z])|([.!?]\s+[a-z])/g, m => m.toUpperCase());
}
function romanToDevanagariBasic(input) {
  // Practical lightweight Roman Hinglish → Devanagari transliterator (offline)
  let s = input.toLowerCase();
  const pairs = [
    ["shri","श्री"],["chh","छ"],["ksh","क्ष"],["gya","ज्ञ"],["kh","ख"],["gh","घ"],["ch","च"],["jh","झ"],
    ["th","थ"],["dh","ध"],["ph","फ"],["bh","भ"],["sh","श"],["ng","ंग"],["ny","न्य"],["aa","ा"],
    ["ee","ी"],["oo","ू"],["ai","ै"],["au","ौ"],["k","क"],["g","ग"],["j","ज"],["t","त"],["d","द"],
    ["n","न"],["p","प"],["b","ब"],["m","म"],["y","य"],["r","र"],["l","ल"],["v","व"],["w","व"],
    ["s","स"],["h","ह"],["f","फ"],["z","ज़"],["q","क"],["x","क्स"],["a","ा"],["i","ि"],["u","ु"],
    ["e","े"],["o","ो"],["c","क"],
  ];
  let out = "", i = 0;
  while (i < s.length) {
    const ch = s[i];
    if (!/[a-z]/.test(ch)) { out += input[i]; i++; continue; }
    let matched = false;
    for (const [k, v] of pairs) {
      if (s.startsWith(k, i)) {
        // Standalone leading vowel handling
        if (i === 0 || !/[a-z]/.test(s[i - 1])) {
          const lead = { "ा":"आ","ि":"इ","ी":"ई","ु":"उ","ू":"ऊ","े":"ए","ै":"ऐ","ो":"ओ","ौ":"औ" }[v];
          if (k === "a" && s[i + 1] && /[a-z]/.test(s[i + 1])) out += "अ";
          else out += lead || v;
        } else {
          out += v;
        }
        i += k.length; matched = true; break;
      }
    }
    if (!matched) { out += ch; i++; }
  }
  return out;
}

function saveBatchSession() {
  try {
    const done = batchItems.filter(it => it.status === "done").map(it => ({
      name: it.file?.name || it.label || "audio",
      label: it.label || it.file?.name || "audio",
      langOverride: it.langOverride,
      lang: it.lang,
      rtf: it.rtf,
      durationSec: it.durationSec,
      words: it.words,
      text: it.text,
    }));
    if (done.length) localStorage.setItem(BATCH_SESSION_KEY, JSON.stringify({ ts: Date.now(), items: done }));
  } catch {}
}
function checkBatchSessionRestore() {
  try {
    const raw = localStorage.getItem(BATCH_SESSION_KEY);
    if (!raw) return;
    const data = JSON.parse(raw);
    if (!data?.items?.length) return;
    $("batchRestoreText").textContent = `💾 Saved batch session found (${data.items.length} transcripts).`;
    $("batchRestoreBanner").hidden = false;
  } catch {}
}

function renderBookmarksStrip() {
  const strip = $("bookmarksStrip");
  if (!strip) return;
  if (!bookmarks.length) { strip.hidden = true; return; }
  strip.hidden = false;
  strip.innerHTML = `<span style="font-size:11px;font-weight:700;color:var(--c-amber);">★ Highlights:</span>` +
    bookmarks.map((b, i) => `<span class="bm-chip" onclick="window._jumpBookmark(${b.time})" title="${esc(b.note || "")}">
      ${fmtSrtTime(b.time, ".").slice(3, 8)}${b.note ? ` · ${esc(b.note.slice(0, 20))}` : ""}
      <span class="bm-del" onclick="event.stopPropagation();window._delBookmark(${i})">✕</span>
    </span>`).join("");
}
window._jumpBookmark = t => {
  const pl = $("player");
  if (pl && pl.duration) { pl.currentTime = Math.min(pl.duration, t); pl.play(); }
  else toast(`Bookmark at ${fmtSrtTime(t, ".").slice(3, 8)}`);
};
window._delBookmark = i => { bookmarks.splice(i, 1); renderBookmarksStrip(); };

function openCompareModal(saveAFirst = false) {
  const curText = fullPlainText(romanizeMode);
  if (saveAFirst || !compareSnapA) {
    compareSnapA = {
      label: `Snapshot A (${lastLangUsed || settings.langMode} · B${settings.beam})`,
      words: curText ? curText.split(/\s+/).filter(Boolean).length : 0,
      speed: lastSpeedRtf ? `${lastSpeedRtf.toFixed(1)}× RT` : "—",
      text: curText,
    };
    toast("Snapshot A saved! Re-run with another setting to compare.");
  }
  const curWords = curText ? curText.split(/\s+/).filter(Boolean).length : 0;
  $("compareHeadA").textContent = `${compareSnapA.label} · ${compareSnapA.words}w · ${compareSnapA.speed}`;
  $("compareHeadB").textContent = `Current B (${lastLangUsed || settings.langMode} · B${settings.beam}) · ${curWords}w · ${lastSpeedRtf ? lastSpeedRtf.toFixed(1) + "× RT" : "—"}`;
  $("compareBodyA").textContent = compareSnapA.text || "(Empty)";
  $("compareBodyB").textContent = curText || "(Empty)";
  const diff = curWords - compareSnapA.words;
  $("compareMeta").textContent = `Word delta: ${diff >= 0 ? "+" : ""}${diff} words. Tip: Switch B1 ↔ B4 or hi ↔ hi-Deva, click Re-run, then open Diff again!`;
  $("compareModal").classList.add("open");
}

function updateBatchReturnBanner() {
  const b = $("batchReturnBanner");
  if (!b) return;
  const it = openedBatchId ? batchItems.find(x => x.id === openedBatchId) : null;
  if (!it) { b.hidden = true; return; }
  const idx = batchItems.indexOf(it);
  $("batchReturnName").textContent = `Batch (${idx + 1}/${batchItems.length}): ${it.label || it.file?.name || "file"} (${it.lang || "?"})`;
  $("btnBatchPrev").disabled = idx <= 0;
  $("btnBatchNext").disabled = idx >= batchItems.length - 1;
  b.hidden = false;
}

// -------------------- Persistence --------------------
function loadSettings() {
  try {
    const raw = localStorage.getItem(STORAGE_SETTINGS);
    return raw ? { ...DEFAULT_SETTINGS, ...JSON.parse(raw) } : { ...DEFAULT_SETTINGS };
  } catch { return { ...DEFAULT_SETTINGS }; }
}
function saveSettings() { try { localStorage.setItem(STORAGE_SETTINGS, JSON.stringify(settings)); } catch {} }
function getLastLang() {
  try { const l = localStorage.getItem(STORAGE_LAST_LANG); return l === "en" || l === "hi" ? l : "hi"; } catch { return "hi"; }
}
function setLastLang(l) { try { localStorage.setItem(STORAGE_LAST_LANG, l === "en" ? "en" : "hi"); } catch {} }
function resolveLangCode(lang) { return lang === "en" ? "en" : lang === "hi-Deva" ? "hi-Deva" : (settings.autoHiScript || "hi"); }
function loadHistory() { try { return JSON.parse(localStorage.getItem(STORAGE_HISTORY) || "[]"); } catch { return []; } }
function saveHistory(items) { try { localStorage.setItem(STORAGE_HISTORY, JSON.stringify(items.slice(0, 50))); } catch {} }
function loadProfiles() { try { return JSON.parse(localStorage.getItem(STORAGE_PROFILES) || "[]"); } catch { return []; } }
function saveProfiles(p) { try { localStorage.setItem(STORAGE_PROFILES, JSON.stringify(p)); } catch {} }

let draftTimer = null;
function scheduleDraftSave() {
  if (!settings.autoDraft) return;
  clearTimeout(draftTimer);
  draftTimer = setTimeout(() => {
    const text = fullPlainText().trim();
    if (!text) return;
    try {
      localStorage.setItem(STORAGE_DRAFT, JSON.stringify({
        text,
        lang: lastLangUsed || settings.langMode,
        durationSec: lastDurationSec,
        savedAt: Date.now(),
      }));
    } catch {}
  }, 1800);
}
function clearDraft() { try { localStorage.removeItem(STORAGE_DRAFT); } catch {} $("draftBanner").hidden = true; }
function checkDraftOnBoot() {
  if (!settings.autoDraft) return;
  try {
    const raw = localStorage.getItem(STORAGE_DRAFT);
    if (!raw) return;
    const d = JSON.parse(raw);
    if (d && d.text && d.text.trim()) $("draftBanner").hidden = false;
  } catch {}
}

// -------------------- Devanagari -> Roman Hinglish Transliterator --------------------
const DEVA_VOWELS = {
  "अ":"a","आ":"aa","इ":"i","ई":"ee","उ":"u","ऊ":"oo","ऋ":"ri","ए":"e","ऐ":"ai","ओ":"o","औ":"au","अं":"an","अः":"ah",
  "ऑ":"o","ऍ":"e",
};
const DEVA_MATRAS = {
  "ा":"a","ि":"i","ी":"ee","ु":"u","ू":"oo","ृ":"ri","े":"e","ै":"ai","ो":"o","ौ":"au","ं":"n","ँ":"n","ः":"h","ॉ":"o","ॅ":"e",
};
const DEVA_CONS = {
  "क":"k","ख":"kh","ग":"g","घ":"gh","ङ":"ng",
  "च":"ch","छ":"chh","ज":"j","झ":"jh","ञ":"ny",
  "ट":"t","ठ":"th","ड":"d","ढ":"dh","ण":"n",
  "त":"t","थ":"th","द":"d","ध":"dh","न":"n",
  "प":"p","फ":"ph","ब":"b","भ":"bh","म":"m",
  "य":"y","र":"r","ल":"l","व":"v","श":"sh","ष":"sh","स":"s","ह":"h",
  "ळ":"l","क्ष":"ksh","त्र":"tr","ज्ञ":"gy","क़":"q","ख़":"kh","ग़":"gh","ज़":"z","ड़":"r","ढ़":"rh","फ़":"f",
};
function devanagariToRoman(input) {
  let out = "";
  const s = String(input || "");
  for (let i = 0; i < s.length; i++) {
    const ch = s[i];
    const next = s[i + 1] || "";
    const pair = ch + next;
    if (pair === "क़" || pair === "ख़" || pair === "ग़" || pair === "ज़" || pair === "ड़" || pair === "ढ़" || pair === "फ़") {
      const base = DEVA_CONS[pair] || ch;
      const after = s[i + 2] || "";
      i++;
      if (after === "्") { out += base; i++; }
      else if (DEVA_MATRAS[after]) { out += base + DEVA_MATRAS[after]; i++; }
      else { out += base + (after && (DEVA_CONS[after] || DEVA_VOWELS[after]) ? "a" : ""); }
      continue;
    }
    if (DEVA_CONS[ch]) {
      const base = DEVA_CONS[ch];
      if (next === "्") { out += base; i++; }
      else if (DEVA_MATRAS[next]) { out += base + DEVA_MATRAS[next]; i++; }
      else if (next && (DEVA_CONS[next] || next === "ं" || next === "ँ")) { out += base + "a"; }
      else { out += base; }
    } else if (DEVA_VOWELS[ch]) {
      out += DEVA_VOWELS[ch];
    } else if (DEVA_MATRAS[ch]) {
      out += DEVA_MATRAS[ch];
    } else if (ch === "।") {
      out += ".";
    } else if (ch === "॥") {
      out += ".";
    } else if (ch === "्" || ch === "़") {
      // skip stray halant/nukta
    } else {
      out += ch;
    }
  }
  return out;
}
function displayWord(txt) { return romanizeMode ? devanagariToRoman(txt) : txt; }

// -------------------- UI Feedback --------------------
function toast(msg, ms = 2500) {
  const wrap = $("toastWrap");
  const el = document.createElement("div");
  el.className = "toast";
  el.textContent = msg;
  wrap.appendChild(el);
  setTimeout(() => {
    el.style.opacity = "0";
    el.style.transform = "translateY(8px)";
    el.style.transition = "all 0.24s ease";
    setTimeout(() => el.remove(), 240);
  }, ms);
}

function setStatus(html, state = null, pillText = null) {
  $("statusMsg").innerHTML = html;
  if (state) $("enginePill").className = "status-pill " + state;
  if (pillText) $("enginePillText").textContent = pillText;
}

function setProgress(show, label = "", done = 0) {
  const b = $("progressBanner");
  b.hidden = !show;
  if (!show) return;
  const pct = Math.max(0, Math.min(100, Math.round(done * 100)));
  $("progressLabel").textContent = label;
  $("progressFill").style.width = pct + "%";
  $("progressPct").textContent = pct + "%";
}

function setBusy(b) {
  busyFlag = b;
  $("fileInput").disabled = b || !ready;
  $("btnRecord").disabled = !ready || (b && !recording);
  $("btnClear").disabled = !ready;
  $("btnRerun").disabled = !ready || b || !lastAudioPcm;
  $("btnBatchStart").disabled = !ready || batchRunning || !batchItems.some(it => it.status === "queued");
  const ovBar = $("batchOverallBar");
  if (ovBar) {
    if (!batchItems.length) { ovBar.hidden = true; }
    else {
      const totDone = doneItems.length;
      const totElapsed = doneItems.reduce((a, x) => a + (x.elapsedSec || 0), 0);
      const avg = totDone ? totElapsed / totDone : 0;
      const rem = batchItems.filter(x => x.status === "queued" || x.status === "running").length;
      const eta = (batchRunning && avg > 0 && rem > 0) ? ` · ETA ~${Math.round(avg * rem)}s` : "";
      ovBar.textContent = `${totDone} / ${batchItems.length} files · Total: ${totElapsed.toFixed(1)}s${eta}`;
      ovBar.hidden = false;
    }
  }
}

function updatePackBadge() {
  $("metricPacks").textContent = [loaded[PACKS.hi.file] ? "HI✓" : "HI", loaded[PACKS.en.file] ? "EN✓" : "EN"].join(" ");
  renderPacksStatus();
}

function updateBeamQuickPill() {
  const b = Number(settings.beam);
  $("btnBeamQuick").textContent = b <= 1 ? "⚡ B1 Fast" : `🎯 B${b} Best`;
}

function updateDiagnosticsUI() {
  $("diagCoi").textContent = lastDiag.coi ? "true ✓" : "false ✗";
  $("diagCoi").style.color = lastDiag.coi ? "var(--c-emerald)" : "var(--c-rose)";
  $("diagSab").textContent = lastDiag.sab ? "Available ✓" : "Unavailable ✗";
  $("diagSab").style.color = lastDiag.sab ? "var(--c-emerald)" : "var(--c-rose)";
  $("diagCores").textContent = String(lastDiag.cores);
  $("diagThreads").textContent = `${lastDiag.threads}T`;
  $("diagThreads").style.color = lastDiag.threads > 1 ? "var(--c-emerald)" : "var(--c-amber)";
  $("diagSimd").textContent = lastDiag.relaxed ? "Relaxed SIMD" : "SIMD128";
  $("diagNote").textContent = lastDiag.mtError || (lastDiag.threads > 1 ? "Multi-threading active!" : "Single thread");
  $("diagNote").style.color = lastDiag.mtError ? "var(--c-amber)" : "var(--c-emerald)";
}

// -------------------- Appearance & Settings Sync --------------------
function applyAppearance() {
  const root = document.documentElement;
  document.body.dataset.mode = settings.themeMode;
  document.body.dataset.theme = settings.themePreset;
  root.style.setProperty("--glass-blur", settings.blur + "px");
  root.style.setProperty("--glass-alpha", (settings.opacity / 100).toFixed(2));
  root.style.setProperty("--transcript-size", settings.fontSize + "px");
  document.body.classList.toggle("no-orbs", !settings.orbs);

  $("iconTheme").innerHTML = settings.themeMode === "dark"
    ? `<circle cx="12" cy="12" r="4"/><path d="M12 2v2m0 16v2M4.93 4.93l1.41 1.41m11.32 11.32 1.41 1.41M2 12h2m16 0h2M4.93 19.07l1.41-1.41m11.32-11.32 1.41-1.41"/>`
    : `<path d="M21 12.79A9 9 0 1 1 11.21 3a7 7 0 0 0 9.79 9.79Z"/>`;
  $("modeDark").classList.toggle("active", settings.themeMode === "dark");
  $("modeLight").classList.toggle("active", settings.themeMode === "light");
  document.querySelectorAll("[data-settheme]").forEach(el => {
    el.classList.toggle("active", el.dataset.settheme === settings.themePreset);
  });
}

function syncSettingsUI() {
  document.querySelectorAll("#langSegmented .seg-btn").forEach(btn => {
    btn.classList.toggle("active", btn.dataset.lang === settings.langMode);
  });
  $("setBeam").value = String(settings.beam);
  updateBeamQuickPill();
  const maxThreads = Math.max(1, Math.min(32, navigator.hardwareConcurrency || 4));
  $("setThreads").max = String(maxThreads);
  $("setThreads").value = String(Math.min(settings.threads, maxThreads));
  $("valThreads").textContent = $("setThreads").value;
  $("setLowCpu").checked = !!settings.lowCpu;
  $("setRelaxed").checked = !!settings.relaxed;
  $("setTinypar").checked = !!settings.tinypar;
  $("setFfmpeg").checked = !!settings.ffmpeg;
  $("setCleanAudio").checked = !!settings.cleanAudio;
  $("setShowTelemetry").checked = settings.showTelemetry !== false;
  $("telemetryStrip").hidden = settings.showTelemetry === false;
  $("setPreload").checked = !!settings.preload;

  $("setSrtChars").value = String(settings.srtChars);
  $("valSrtChars").textContent = String(settings.srtChars);
  $("setSrtDur").value = String(settings.srtDur);
  $("valSrtDur").textContent = Number(settings.srtDur).toFixed(1) + "s";
  $("setBurnSize").value = String(settings.burnSize);
  $("valBurnSize").textContent = String(settings.burnSize);
  $("setBurnMargin").value = String(settings.burnMargin);
  $("valBurnMargin").textContent = settings.burnMargin + "px";
  $("setBurnColor").value = settings.burnColor || "#ffffff";
  $("setBurnBox").value = settings.burnBox || "outline";
  $("setBurnPos").value = settings.burnPos || "bottom";
  $("setBurnFont").value = settings.burnFont || "Noto Sans Devanagari";
  $("customFillersInput").value = settings.customFillers || "";

  $("ctxTitle").value = settings.ctxTitle;
  $("ctxDesc").value = settings.ctxDesc;
  $("ctxCaption").value = settings.ctxCaption;
  $("ctxScore").value = String(settings.ctxScore);
  $("valCtxScore").textContent = Number(settings.ctxScore).toFixed(1);

  $("setSilencePause").checked = !!settings.silencePause;
  $("setAutoDraft").checked = !!settings.autoDraft;
  $("setRawMic").checked = !!settings.rawMic;
  $("setEcho").checked = !!settings.echo;
  $("setNoise").checked = !!settings.noise;
  $("setAgc").checked = !!settings.agc;
  $("setAutoHiScript").value = settings.autoHiScript;
  $("setLidMinP").value = String(settings.lidMinP);
  $("valLidMinP").textContent = settings.lidMinP + "%";
  $("setVadFloor").value = String(settings.vadFloor);
  $("valVadFloor").textContent = settings.vadFloor + " dB";
  $("setAutoScroll").checked = !!settings.autoScroll;

  $("setBlur").value = String(settings.blur);
  $("valBlur").textContent = settings.blur + "px";
  $("setOpacity").value = String(settings.opacity);
  $("valOpacity").textContent = settings.opacity + "%";
  $("setFontSize").value = String(settings.fontSize);
  $("valFontSize").textContent = settings.fontSize + "px";
  $("setOrbs").checked = !!settings.orbs;

  const coi = self.crossOriginIsolated && typeof SharedArrayBuffer === "function";
  $("coiHint").textContent = coi ? `Multi-thread ready (1–${maxThreads} cores detected)` : "Single-thread only (no COOP/COEP)";
  applyAppearance();
  renderContextProfiles();
  renderDictionaryRules();
  if (window.TinySmart) {
    const sc = TinySmart.cfg;
    $("smAutoDetect").checked = !!sc.autoDetect;
    $("smVoiceCmd").checked = !!sc.voiceCmd;
    $("smAutoSummary").checked = !!sc.autoSummary;
    $("smSilenceCut").checked = !!sc.silenceCut;
    $("smAutoName").checked = !!sc.autoName;
    $("smNumFormat").checked = !!sc.numFormat;
    $("smBilingualSrt").checked = !!sc.bilingualSrt;
    $("smOllama").checked = !!sc.ollama;
    $("smWifiSync").checked = !!sc.wifiSync;
    $("smChapters").checked = sc.chapters !== false;
    $("smDialogue").checked = sc.dialogue !== false;
    $("smHashtags").checked = sc.hashtags !== false;
    $("smTts").checked = sc.tts !== false;
    $("smPii").checked = sc.pii !== false;
    $("smProfanity").checked = sc.profanity !== false;
    $("smHeatmap").checked = sc.heatmap !== false;
    $("smBackup").checked = sc.backup !== false;
    $("smQuoteCard").checked = sc.quoteCard !== false;
    $("smGlobalSearch").checked = sc.globalSearch !== false;
    $("smBannedWords").value = sc.bannedWords || "";
    applySmartVisibility();
  }
}

function applySmartVisibility() {
  if (!window.TinySmart) return;
  const sc = TinySmart.cfg;
  $("btnSmartSummary").hidden = sc.autoSummary === false;
  const showCh = sc.chapters !== false, showTags = sc.hashtags !== false;
  $("btnChapters").hidden = !showCh && !showTags;
  $("btnChapters").textContent = (showCh && showTags) ? "📑 Ch." : showCh ? "📑 Ch." : "# Tags";
  $("btnSpeakerTurns").hidden = sc.dialogue === false;
  $("btnReadAloud").hidden = sc.tts === false;
  if (sc.tts === false && TinySmart.speaking) { TinySmart.stopSpeak(); $("btnReadAloud").textContent = "🔊 Read"; }
  $("btnRedactPii").hidden = sc.pii === false;
  $("btnMaskAbuse").hidden = sc.profanity === false;
  $("smBannedWords").hidden = sc.profanity === false;
  $("smBackupGroup").hidden = sc.backup === false;
  $("btnQuoteCard").hidden = sc.quoteCard === false;
  $("btnGlobalSearch").hidden = sc.globalSearch === false;
  $("btnWifiSync").hidden = sc.wifiSync === false;
  $("btnExpDualSrt").hidden = sc.bilingualSrt === false;
  $("btnSilenceCut").hidden = sc.silenceCut === false;
  $("btnOllamaProof").hidden = sc.ollama === false;
  updateScriptHeatmap();
}

function updateScriptHeatmap() {
  const wrap = $("scriptHeatmapWrap"), bar = $("scriptHeatmapBar");
  if (!wrap || !bar || !window.TinySmart) return;
  if (TinySmart.cfg.heatmap === false) { wrap.hidden = true; return; }
  const txt = fullPlainText();
  if (!txt || txt.trim().length < 15) { wrap.hidden = true; return; }
  const bins = TinySmart.computeScriptHeatmap(txt, 24);
  if (!bins.length) { wrap.hidden = true; return; }
  const col = { hi: "#34d399", en: "#38bdf8", mix: "#fbbf24", idle: "rgba(148,163,184,0.2)" };
  bar.innerHTML = bins.map(b => `<span style="background:${col[b.type]};" title="${b.type.toUpperCase()}: ${esc(b.snippet)}"></span>`).join("");
  wrap.hidden = false;
}

// -------------------- Fetch & Gunzip --------------------
async function fetchModelFile(url) {
  const r = await fetch(url + ".gz");
  if (r.ok) return r;
  const plain = await fetch(url);
  if (!plain.ok) throw new Error(`${url}: ${plain.status} ${plain.statusText}`);
  return plain;
}
async function gunzip(buf) {
  const b = new Uint8Array(buf, 0, Math.min(2, buf.byteLength));
  if (b[0] !== 0x1f || b[1] !== 0x8b) return buf;
  return new Response(new Blob([buf]).stream().pipeThrough(new DecompressionStream("gzip"))).arrayBuffer();
}
const getBuf = f => fetch(f).then(r => { if (!r.ok) throw new Error(`${f}: ${r.status}`); return r.arrayBuffer(); });
async function pickWasm(name) {
  if (settings.relaxed) {
    try {
      const b = await getBuf("/" + name + "-relaxed.wasm");
      if (WebAssembly.validate(b)) return { buf: b, relaxed: true };
    } catch {}
  }
  return { buf: await getBuf("/" + name + ".wasm"), relaxed: false };
}
// Cached word timeline arrays for O(log N) playback highlighting
let cachedWordEls = [];
let cachedWordTimes = [];
let cachedWordParas = [];
let activeWordEl = null;

// Saved WASM cache for lazy tinylid startup (saves RAM when in manual HI/EN mode!)
let lidPendingInit = null;
let lidBootPromise = null;

function ensureLidReady() {
  if (lidWorker && lidLangs) return Promise.resolve(true);
  if (lidBootPromise) return lidBootPromise;
  if (!lidPendingInit) return Promise.resolve(false);
  const { wasm, mt, threads } = lidPendingInit;
  lidBootPromise = (async () => {
    try {
      const lidBin = await fetchModelFile(MODEL_BASE + "tinylid.bin").then(r => r.arrayBuffer()).then(gunzip);
      const wCopy = wasm.slice(0);
      const mCopy = mt ? mt.slice(0) : null;
      return await new Promise(resolve => {
        lidWorker = makeInlineWorker("lid-src");
        lidWorker.onmessage = ev => {
          const m = ev.data;
          if (m.type === "ready") { lidLangs = m.langs; updatePackBadge(); resolve(true); }
          else if (m.type === "probs") { lidWait[m.id]?.(m.probs); delete lidWait[m.id]; }
          else if (m.type === "error") { resolve(false); }
        };
        lidWorker.postMessage({
          type: "init",
          wasm: wCopy,
          mt: mCopy,
          model: lidBin,
          threads: Math.min(threads, 2),
          helper: $("helper-src").textContent,
        }, [wCopy, lidBin].concat(mCopy ? [mCopy] : []));
      });
    } catch {
      lidBootPromise = null;
      return false;
    }
  })();
  return lidBootPromise;
}

function unloadModelsAndFreeRam(specificFile = null) {
  if (!worker || !ready) return;
  if (recording) stopMic();
  worker.postMessage({ type: "unload", file: specificFile });
  if (!specificFile && lidWorker) {
    lidWorker.terminate();
    lidWorker = null;
    lidLangs = null;
    lidBootPromise = null;
  }
}

// -------------------- Engine Boot --------------------
async function bootEngine() {
  ready = false;
  setBusy(true);
  Object.keys(loaded).forEach(k => delete loaded[k]);
  Object.keys(loading).forEach(k => delete loading[k]);
  updatePackBadge();

  if (worker) { worker.terminate(); worker = null; }
  if (lidWorker) { lidWorker.terminate(); lidWorker = null; lidLangs = null; lidBootPromise = null; }

  const coi = self.crossOriginIsolated && typeof SharedArrayBuffer === "function";
  const wantThreads = coi ? Math.max(1, Math.min(settings.threads, navigator.hardwareConcurrency || 1)) : 1;
  setStatus("Loading TinyASR WebAssembly runtime, Silero VAD & tinypar…", "busy", "Loading");

  try {
    const [singleWasm, mtWasmObj, vad, para] = await Promise.all([
      pickWasm("tinyasr"),
      wantThreads > 1 ? pickWasm("tinyasr-mt").catch(() => null) : Promise.resolve(null),
      fetchModelFile(MODEL_BASE + "silero_vad.onnx").then(r => r.arrayBuffer()).then(gunzip),
      fetchModelFile(MODEL_BASE + "tinypar.tpar").then(r => r.arrayBuffer()).then(gunzip).catch(() => null),
    ]);

    relaxedActive = !!(mtWasmObj ? mtWasmObj.relaxed : singleWasm.relaxed);
    // Keep lightweight WASM copies only for lazy tinylid init (saves ~64 MiB when Auto isn't used!)
    lidPendingInit = {
      wasm: singleWasm.buf.slice(0),
      mt: mtWasmObj ? mtWasmObj.buf.slice(0) : null,
      threads: wantThreads,
    };

    const makeInlineWorkerLocal = scriptId => {
      const src = URL.createObjectURL(new Blob([$("threads-src").textContent, $(scriptId).textContent], { type: "text/javascript" }));
      const w = new Worker(src);
      const cleanup = () => URL.revokeObjectURL(src);
      w.addEventListener("message", cleanup, { once: true });
      w.addEventListener("error", cleanup, { once: true });
      return w;
    };
    window.makeInlineWorker = makeInlineWorkerLocal;

    worker = makeInlineWorkerLocal("worker-src");
    worker.onmessage = onWorkerMessage;
    worker.postMessage({
      type: "init",
      wasm: singleWasm.buf,
      mt: mtWasmObj ? mtWasmObj.buf : null,
      vad,
      para,
      usePara: settings.tinypar,
      threads: wantThreads,
      relaxedUsed: relaxedActive,
      helper: $("helper-src").textContent,
    }, [singleWasm.buf, vad].concat(para ? [para] : []).concat(mtWasmObj ? [mtWasmObj.buf] : []));

    if (settings.langMode === "auto") {
      ensureLidReady();
    }
  } catch (err) {
    lastDiag.mtError = err.message;
    updateDiagnosticsUI();
    setStatus("Failed to initialize WASM engine: " + esc(err.message), "err", "Error");
  }
}

function sendContextToWorker() {
  if (!worker) return;
  worker.postMessage({
    type: "setContext",
    ctx: { title: settings.ctxTitle.trim(), description: settings.ctxDesc.trim(), caption: settings.ctxCaption.trim(), score: Number(settings.ctxScore) || 0 },
  });
}

function onWorkerMessage(ev) {
  const m = ev.data;
  if (m.type === "ready") {
    ready = true;
    activeThreads = m.threads || 1;
    engineVersion = m.version || 0;
    lastDiag = {
      coi: !!m.coi,
      sab: !!m.sab,
      cores: navigator.hardwareConcurrency || 1,
      threads: activeThreads,
      relaxed: !!m.relaxed,
      mtError: m.mtError || null,
    };
    updateDiagnosticsUI();
    const simdLabel = relaxedActive ? "Relaxed SIMD" : "SIMD128";
    $("runtimeBadge").textContent = `${activeThreads}T · ${simdLabel} · v${engineVersion || "?"}`;
    setBusy(false);
    sendContextToWorker();
    setStatus(`Ready (${activeThreads}T, ${simdLabel}). Hindi & English packs installed locally.`, "ready", "Ready");
    updatePackBadge();
    if (settings.preload) preloadBothPacks();
  } else if (m.type === "unloaded") {
    for (const f of m.files || []) delete loaded[f];
    updatePackBadge();
    toast(`Freed ${m.count || 0} model pack(s) from RAM`);
  } else if (m.type === "loaded") {
    loaded[m.file] = true;
    setProgress(false);
    loading[m.file]?.done();
    delete loading[m.file];
    updatePackBadge();
    toast(`Loaded ${m.file} in ${(m.ms / 1000).toFixed(2)}s`);
  } else if (m.type === "error") {
    if (m.jobId && m.jobId !== "main" && batchResolvers[m.jobId]) {
      batchResolvers[m.jobId].reject(new Error(m.text));
      delete batchResolvers[m.jobId];
      return;
    }
    setBusy(false);
    setProgress(false);
    stopJobTimer();
    $("telTime").textContent = "Error";
    setStatus("Error: " + esc(m.text), "err", "Error");
    toast("Error: " + m.text.slice(0, 80), 4000);
  } else if (m.type === "events") {
    handleSessionEvents(m);
  } else if (m.type === "filewords") {
    if (m.jobId === "main") {
      paras[paras.length - 1].push(...m.words);
      renderTranscript();
      scheduleDraftSave();
    } else if (batchResolvers[m.jobId]) {
      batchResolvers[m.jobId].words.push(...m.words);
    }
  } else if (m.type === "progress") {
    if (m.jobId === "main") {
      const d = m.done || 0;
      const el = jobStartPerf ? (performance.now() - jobStartPerf) / 1000 : 0;
      const eta = d > 0.04 ? el * (1 - d) / d : 0;
      const liveRtf = (el > 0.2 && lastAudioSecForJob > 0) ? (lastAudioSecForJob * d) / el : 0;
      if (liveRtf > 0) $("metricSpeed").textContent = `${liveRtf.toFixed(1)}× RT`;
      if (el > 0) $("telTime").textContent = `${Math.round(d * 100)}% · ${el.toFixed(1)}s` + (eta > 0.2 ? ` · ETA ~${eta.toFixed(0)}s` : "");
      setProgress(true, `Transcribing (${LANG_LABEL[m.lang] || m.lang})…`, d);
      setStatus(`Transcribing… ${Math.round(d * 100)}% · Elapsed ${el.toFixed(1)}s` + (eta > 0.2 ? ` · ETA ~${eta.toFixed(0)}s` : ""), "busy", "Working");
    } else if (batchResolvers[m.jobId]) {
      batchResolvers[m.jobId].onProgress?.(m.done, m.lang);
    }
  } else if (m.type === "filedone") {
    if (m.jobId === "main") {
      const speed = m.rtf > 0 ? 1 / m.rtf : 0;
      lastSpeedRtf = speed;
      lastLangUsed = m.lang;
      lastDurationSec = m.durationSec || 0;
      lastAsrSec = m.elapsedSec || 0;
      stopJobTimer();
      const totalTook = lastDecodeSec + lastAsrSec;
      $("telTime").textContent = lastDecodeSec > 0.05
        ? `Decode ${lastDecodeSec.toFixed(1)}s · ASR ${lastAsrSec.toFixed(1)}s · Total ${totalTook.toFixed(1)}s`
        : `Took ${lastAsrSec.toFixed(1)}s`;
      $("metricSpeed").textContent = speed ? `${speed.toFixed(1)}× RT` : "—";
      $("metricEou").textContent = "Done";
      setProgress(false);
      setBusy(false);
      if (loadDictionary().length) {
        const rawTxt = wordsToText(paras.flat());
        const fixedTxt = applyDictionaryRules(rawTxt);
        if (fixedTxt !== rawTxt) { editedText = fixedTxt; renderTranscript(); }
      }
      if (window.TinySmart) {
        let smartTxt = editedText !== null ? editedText : wordsToText(paras.flat());
        const origTxt = smartTxt;
        if (TinySmart.cfg.voiceCmd) smartTxt = TinySmart.applyVoiceCommands(smartTxt);
        if (TinySmart.cfg.numFormat) smartTxt = TinySmart.formatNumbersUrls(smartTxt);
        if (smartTxt !== origTxt) { editedText = smartTxt; renderTranscript(); }
      }
      const wordCount = paras.flat().filter(w => w.text !== "\n" && w.text !== "\n\n").length;
      const sparseNote = (m.durationSec > 30 && wordCount < 15)
        ? ` (Note: only short speech found by VAD — try setting Language manually or check audio track.)`
        : "";
      setStatus(`Done (${esc(LANG_LABEL[m.lang] || m.lang)}) — ${speed.toFixed(1)}× RT · took ${totalTook.toFixed(1)}s (${m.durationSec.toFixed(1)}s audio).${sparseNote}`, "ready", "Ready");
      updateExportButtons();
      scheduleDraftSave();
      updateTelemetry();
    } else if (batchResolvers[m.jobId]) {
      batchResolvers[m.jobId].resolve(m);
      delete batchResolvers[m.jobId];
    }
  } else if (m.type === "stopped") {
    updateExportButtons();
    scheduleDraftSave();
  }
}

function handleSessionEvents(m) {
  if (m.reset) { paras[paras.length - 1].length = 0; openW = []; tail = []; }
  for (const e of m.ev || []) {
    if (e.type === "commit") { paras[paras.length - 1].push(...e.words); openW = []; tail = []; editedText = null; }
    else if (e.type === "replace") { const cur = paras[paras.length - 1]; cur.splice(0, cur.length, ...e.words); openW = []; tail = []; editedText = null; }
    else if (e.type === "partial") { openW = e.open || []; tail = e.tail || []; }
    else if (e.type === "eou") { $("metricEou").textContent = `EOU ${Math.round((e.p || 0) * 100)}%`; }
  }
  renderTranscript();
  updateTeleprompter();
  scheduleDraftSave();
}

// -------------------- Model Pack Loading --------------------
function ensurePack(packKey) {
  const pack = PACKS[packKey];
  if (!pack) return Promise.reject(new Error("Unknown pack: " + packKey));
  if (loaded[pack.file]) return Promise.resolve();
  if (loading[pack.file]) return loading[pack.file].p;
  let done;
  const p = new Promise(res => done = res);
  loading[pack.file] = { p, done };
  (async () => {
    try {
      setProgress(true, `Loading ${pack.label} (${pack.mb} MiB)…`, 0);
      const r = await fetchModelFile(MODEL_BASE + pack.file);
      const total = +r.headers.get("content-length") || pack.mb * 1024 * 1024;
      const rd = r.body.getReader();
      const parts = [];
      let got = 0;
      for (;;) {
        const { done: d, value } = await rd.read();
        if (d) break;
        parts.push(value);
        got += value.length;
        setProgress(true, `Reading ${pack.label}… ${(got / 1e6).toFixed(1)} / ${(total / 1e6).toFixed(1)} MB`, got / total);
      }
      setProgress(true, `Unpacking ${pack.label}…`, 1);
      const buf = await gunzip(await new Blob(parts).arrayBuffer());
      worker.postMessage({ type: "model", file: pack.file, buf }, [buf]);
    } catch (err) {
      setProgress(false);
      delete loading[pack.file];
      setStatus(`Failed loading ${pack.label}: ${esc(err.message)}`, "err", "Error");
    }
  })();
  return p;
}

async function preloadBothPacks() {
  if (!ready) return;
  try { await ensurePack("hi"); await ensurePack("en"); toast("Hindi & English packs ready in RAM!"); }
  catch (err) { toast("Preload failed: " + err.message); }
}

// -------------------- tinylid (HI / EN Only — capped 30s & native typed sort) --------------------
function speechOnly(a) {
  const maxSamples = Math.min(a.length, 30 * 16000);
  const hop = 480, nf = Math.floor(maxSamples / hop);
  if (!nf) return a.subarray(0, 0);
  const db = new Float32Array(nf);
  for (let f = 0; f < nf; f++) {
    let e = 0;
    const base = f * hop;
    for (let i = base; i < base + hop; i++) e += a[i] * a[i];
    db[f] = 10 * Math.log10(e / hop + 1e-12);
  }
  const sorted = db.slice().sort();
  const floor = sorted[Math.floor(nf * 0.1)];
  const thr = Math.max(floor + 12, settings.vadFloor);
  const pad = Math.round(0.2 / 0.03);
  const keep = new Uint8Array(nf);
  for (let f = 0; f < nf; f++) {
    if (db[f] > thr) {
      const lo = Math.max(0, f - pad), hi = Math.min(nf - 1, f + pad);
      for (let g = lo; g <= hi; g++) keep[g] = 1;
    }
  }
  let count = 0;
  for (let f = 0; f < nf; f++) count += keep[f];
  const out = new Float32Array(count * hop);
  let o = 0;
  for (let f = 0; f < nf; f++) if (keep[f]) { out.set(a.subarray(f * hop, (f + 1) * hop), o); o += hop; }
  return out;
}
function detectLangRaw(x) {
  if (!lidWorker || !lidLangs) return Promise.resolve(null);
  const id = ++lidSeq;
  return new Promise(res => {
    lidWait[id] = probs => {
      if (!probs) return res(null);
      let hiP = 0, enP = 0;
      for (let i = 0; i < probs.length; i++) {
        if (lidLangs[i] === "hi") hiP = probs[i];
        else if (lidLangs[i] === "en") enP = probs[i];
      }
      const pair = hiP + enP;
      const relHi = pair > 0 ? hiP / pair : 0.5;
      const relEn = pair > 0 ? enP / pair : 0.5;
      res({ pick: hiP >= enP ? "hi" : "en", relP: Math.max(relHi, relEn), relHi, relEn });
    };
    lidWorker.postMessage({ type: "predict", id, x }, [x.buffer]);
  });
}
function showLidBars(r, sec) {
  const el = $("lidBars");
  if (!r) { el.hidden = true; return; }
  el.hidden = false;
  const hiPct = Math.round(r.relHi * 100);
  const enPct = Math.round(r.relEn * 100);
  el.innerHTML = `<span style="color:var(--text-3);font-size:11px;">tinylid (${sec.toFixed(1)}s):</span>
    <span class="lid-chip">HI ${hiPct}% <span class="lid-mini-bar"><span style="width:${hiPct}%"></span></span></span>
    <span class="lid-chip">EN ${enPct}% <span class="lid-mini-bar"><span style="width:${enPct}%"></span></span></span>`;
}
async function detectHiEn(audio, maxSec = 20) {
  await ensureLidReady();
  const sp = speechOnly(audio);
  const sec = Math.min(maxSec, sp.length / 16000);
  if (sec < 0.6) return null;
  const r = await detectLangRaw(sp.slice(0, Math.floor(sec * 16000)));
  if (r) showLidBars(r, sec);
  return r;
}

// -------------------- Waveform Peaks & Clickable Timeline --------------------
function computeWaveformPeaks(pcm, buckets = 110) {
  if (!pcm || !pcm.length) return null;
  const out = new Float32Array(buckets);
  const step = pcm.length / buckets;
  let maxVal = 1e-4;
  for (let b = 0; b < buckets; b++) {
    const start = Math.floor(b * step);
    const end = Math.min(pcm.length, Math.floor((b + 1) * step));
    let sumSq = 0;
    const cnt = Math.max(1, end - start);
    // Stride large buckets so computation stays instant even for long files
    const stride = cnt > 2000 ? Math.floor(cnt / 1000) : 1;
    let sampled = 0;
    for (let i = start; i < end; i += stride) {
      const v = pcm[i];
      sumSq += v * v;
      sampled++;
    }
    const rms = Math.sqrt(sumSq / Math.max(1, sampled));
    out[b] = rms;
    if (rms > maxVal) maxVal = rms;
  }
  // Soft power curve enhances speech bursts vs flat background noise
  for (let b = 0; b < buckets; b++) {
    out[b] = Math.pow(Math.min(1, out[b] / maxVal), 0.78);
  }
  return out;
}

let vizRaf = null;
function formatTimer(ms) {
  const s = Math.max(0, ms / 1000);
  const mm = Math.floor(s / 60), ss = Math.floor(s % 60), d = Math.floor((s * 10) % 10);
  return `${String(mm).padStart(2, "0")}:${String(ss).padStart(2, "0")}.${d}`;
}
function formatShortTime(sec) {
  if (!isFinite(sec) || sec < 0) return "00:00";
  const s = Math.floor(sec);
  return `${String(Math.floor(s / 60)).padStart(2, "0")}:${String(s % 60).padStart(2, "0")}`;
}

function drawVisualizer() {
  const canvas = $("visualizer");
  const ctx = canvas.getContext("2d");
  const w = canvas.width, h = canvas.height;
  ctx.clearRect(0, 0, w, h);

  const cs = getComputedStyle(document.body);
  const grad = ctx.createLinearGradient(0, 0, w, 0);
  grad.addColorStop(0, cs.getPropertyValue("--c-cyan").trim() || "#38bdf8");
  grad.addColorStop(0.5, cs.getPropertyValue("--c-violet").trim() || "#a78bfa");
  grad.addColorStop(1, cs.getPropertyValue("--c-emerald").trim() || "#34d399");

  if (recording && !recording.paused && recording.analyser) {
    const bars = 68, gap = 3, bw = (w - gap * (bars - 1)) / bars;
    const data = new Uint8Array(recording.analyser.frequencyBinCount);
    recording.analyser.getByteFrequencyData(data);
    for (let i = 0; i < bars; i++) {
      const val = data[Math.floor((i / bars) * data.length)] / 255;
      const bh = Math.max(4, val * (h - 6));
      ctx.fillStyle = grad;
      ctx.beginPath();
      ctx.roundRect(i * (bw + gap), (h - bh) / 2, bw, bh, 4);
      ctx.fill();
    }
    $("recTimer").textContent = formatTimer(performance.now() - recording.startMs - recording.pauseAccum);
    vizRaf = requestAnimationFrame(drawVisualizer);
    return;
  }

  // Static clickable real waveform of loaded file or last recording!
  if (lastAudioPeaks && lastAudioPeaks.length) {
    const bars = lastAudioPeaks.length, gap = 2.5, bw = (w - gap * (bars - 1)) / bars;
    const pl = $("player");
    const prog = (pl.duration && isFinite(pl.duration)) ? (pl.currentTime / pl.duration) : 0;
    const dimColor = settings.themeMode === "light" ? "rgba(100, 116, 139, 0.34)" : "rgba(148, 163, 184, 0.34)";
    for (let i = 0; i < bars; i++) {
      const val = Math.max(0.08, lastAudioPeaks[i]);
      const bh = val * (h - 6);
      const frac = i / bars;
      ctx.fillStyle = frac <= prog ? grad : dimColor;
      ctx.beginPath();
      ctx.roundRect(i * (bw + gap), (h - bh) / 2, bw, bh, 3);
      ctx.fill();
    }
    if (prog > 0) {
      const px = prog * w;
      ctx.fillStyle = "#fff";
      ctx.fillRect(px - 1, 2, 2, h - 4);
    }
    vizRaf = null;
    return;
  }

  // Idle dotted line
  const bars = 68, gap = 4, bw = (w - gap * (bars - 1)) / bars;
  ctx.fillStyle = settings.themeMode === "light" ? "rgba(14, 165, 233, 0.35)" : "rgba(56, 189, 248, 0.42)";
  for (let i = 0; i < bars; i++) {
    const bh = 4 + Math.sin(i * 0.45) * 2.2;
    ctx.beginPath();
    ctx.roundRect(i * (bw + gap), (h - bh) / 2, bw, bh, 4);
    ctx.fill();
  }
  vizRaf = null;
}

// -------------------- Custom Liquid Glass Player Sync --------------------
function syncGlassPlayer() {
  const pl = $("player");
  const cur = pl.currentTime || 0;
  const dur = (pl.duration && isFinite(pl.duration)) ? pl.duration : 0;
  $("gpTime").textContent = `${formatShortTime(cur)} / ${formatShortTime(dur)}`;
  if (dur > 0) $("gpSeek").value = String(Math.round((cur / dur) * 1000));
  $("gpPlay").textContent = pl.paused ? "▶" : "❚❚";
  $("gpMute").textContent = (pl.muted || pl.volume === 0) ? "🔇" : "🔊";
  $("gpLoop").classList.toggle("active-toggle", !!pl.loop);
  if (!recording) drawVisualizer();
}

function loadMediaIntoPlayer(url, isVideoHint, paraIndex) {
  const pl = $("player");
  pl.src = url;
  pl.dataset.p = String(paraIndex);
  pl.classList.remove("is-video", "user-hidden");
  $("gpToggleVideo").hidden = true;
  $("btnBurnVideo").hidden = true;
  pl.playbackRate = Number($("gpSpeed").value) || 1;
  $("playerWrap").classList.add("show");

  // Detect REAL video track once metadata loads (prevents black box for audio-only .mp4/.webm!)
  pl.addEventListener("loadedmetadata", () => {
    const hasRealVideo = pl.videoWidth > 0 && pl.videoHeight > 0;
    pl.classList.toggle("is-video", hasRealVideo);
    $("gpToggleVideo").hidden = !hasRealVideo;
    $("gpToggleVideo").textContent = "Hide Video";
    $("btnBurnVideo").hidden = !(hasRealVideo && serverInfo?.ffmpeg && lastFileObj);
    syncGlassPlayer();
  }, { once: true });

  // Also clear hidden video UI if browser says audio-only
  if (!isVideoHint) {
    pl.classList.remove("is-video");
    $("gpToggleVideo").hidden = true;
    $("btnBurnVideo").hidden = true;
  }
  syncGlassPlayer();
}

// -------------------- Live Mic Recording --------------------
async function refreshMicDevices() {
  try {
    const devs = await navigator.mediaDevices.enumerateDevices();
    const sel = $("setMicDevice");
    const keep = settings.micDevice || sel.value;
    sel.innerHTML = `<option value="">Default Microphone</option>`;
    devs.filter(d => d.kind === "audioinput").forEach((d, idx) => {
      const opt = document.createElement("option");
      opt.value = d.deviceId;
      opt.textContent = d.label || `Microphone ${idx + 1}`;
      sel.appendChild(opt);
    });
    if ([...sel.options].some(o => o.value === keep)) sel.value = keep;
  } catch {}
}

async function openMic(onChunk) {
  const audioConstraints = settings.rawMic
    ? { echoCancellation: false, noiseSuppression: false, autoGainControl: false }
    : { echoCancellation: !!settings.echo, noiseSuppression: !!settings.noise, autoGainControl: !!settings.agc };
  if (settings.micDevice) audioConstraints.deviceId = { exact: settings.micDevice };
  const stream = await navigator.mediaDevices.getUserMedia({ audio: audioConstraints });
  const ctx = new AudioContext();
  const analyser = ctx.createAnalyser();
  analyser.fftSize = 128;
  const proc = `class P extends AudioWorkletProcessor{
    constructor(){super();this.r=sampleRate/16000;this.t=0;this.p=0;this.q=0;this.o=[]}
    process(i){
      const c=i[0][0]; if(!c) return true;
      const r=this.r,n=c.length,x=new Float32Array(n);
      for(let j=0;j<n;j++){const a=j>0?c[j-1]:this.p,b=c[j],d=j+1<n?c[j+1]:c[j];x[j]=r>=2?(a+b+d)/3:b;}
      let t=this.t;
      while(t<n-1){const k=Math.floor(t),f=t-k,a=k<0?this.q:x[k];this.o.push(a+(x[k+1]-a)*f);t+=r;}
      this.t=t-n;this.p=c[n-1];this.q=x[n-1];
      if(this.o.length>=640){const o=Float32Array.from(this.o);this.o=[];this.port.postMessage(o,[o.buffer]);}
      return true;
    }
  } registerProcessor("tinyasr-p", P);`;
  const url = URL.createObjectURL(new Blob([proc], { type: "text/javascript" }));
  await ctx.audioWorklet.addModule(url);
  URL.revokeObjectURL(url);
  const src = ctx.createMediaStreamSource(stream);
  const node = new AudioWorkletNode(ctx, "tinyasr-p");
  node.port.onmessage = ev => onChunk(ev.data);
  src.connect(analyser);
  src.connect(node);
  if (ctx.state === "suspended") await ctx.resume();
  refreshMicDevices();
  return { stream, ctx, analyser };
}
function closeMic(m) { try { m.stream.getTracks().forEach(t => t.stop()); } catch {} try { m.ctx.close(); } catch {} }

async function toggleRecord() {
  if (!ready) return;
  if (recording) { stopMic(); return; }
  fileMode = false;
  lastFileObj = null;
  $("btnBurnVideo").hidden = true;
  $("playerWrap").classList.remove("show");
  $("btnSaveWav").hidden = true;
  editedText = null;
  silenceSince = 0;
  autoPausedBySilence = false;

  const isAuto = settings.langMode === "auto";
  const initialLang = isAuto ? getLastLang() : settings.langMode;
  const packKey = MODEL_OF_LANG[initialLang] || "hi";

  setBusy(true);
  try {
    await ensurePack(packKey);
    recAudio = [];
    if (paras[paras.length - 1].length) { paras.push([]); paraSrc.push(null); }
    const rec = { lang: initialLang === "en" ? "en" : "hi", packKey, step: 0, busy: false, done: false, confirmed: false, para: paras[paras.length - 1] };

    const onChunk = x => {
      if (!recording || recording.rec !== rec || recording.paused) return;
      let peak = 0;
      for (const v of x) peak = Math.max(peak, Math.abs(v));
      const dbfsNum = peak > 1e-6 ? 20 * Math.log10(peak) : -120;
      $("dbMeter").textContent = dbfsNum <= -100 ? "-- dBFS" : `${dbfsNum.toFixed(0)} dBFS`;

      // Silence Auto-Pause
      if (settings.silencePause) {
        if (dbfsNum < settings.vadFloor) {
          if (!silenceSince) silenceSince = performance.now();
          if (performance.now() - silenceSince > 3000) {
            autoPausedBySilence = true;
            $("metricEou").textContent = "Silence";
            return;
          }
        } else {
          silenceSince = 0;
          if (autoPausedBySilence) { autoPausedBySilence = false; $("metricEou").textContent = "Listening"; }
        }
      }

      recAudio.push(x.slice());
      worker.postMessage({ type: "audio", x }, [x.buffer]);
      if (isAuto) liveAutoStep(rec);
    };

    const mic = await openMic(onChunk);
    const activeCode = isAuto ? resolveLangCode(initialLang) : settings.langMode;
    worker.postMessage({ type: "start", file: PACKS[packKey].file, lang: activeCode, beam: Number(settings.beam), lowCpu: !!settings.lowCpu });
    recording = { ...mic, rec, paused: false, startMs: performance.now(), pauseAccum: 0, pauseStart: 0 };

    $("btnRecord").disabled = false;
    $("btnRecord").classList.add("recording");
    $("recLabel").textContent = "Stop";
    $("recIcon").innerHTML = `<rect x="6" y="6" width="12" height="12" rx="2"/>`;
    $("btnPause").hidden = false;
    $("btnPause").disabled = false;
    $("pauseLabel").textContent = "Pause";
    $("metricEou").textContent = "Listening";
    setStatus(isAuto ? `Listening… (${LANG_LABEL[activeCode]}, auto-detecting HI/EN)` : `Listening… (${LANG_LABEL[activeCode]})`, "live", "Live");
    if (!vizRaf) drawVisualizer();
  } catch (err) {
    setBusy(false);
    setStatus("Microphone error: " + esc(err.message), "err", "Error");
    toast("Microphone error: " + err.message, 4000);
  }
}

function togglePause() {
  if (!recording) return;
  recording.paused = !recording.paused;
  if (recording.paused) {
    recording.pauseStart = performance.now();
    $("pauseLabel").textContent = "Resume";
    $("metricEou").textContent = "Paused";
    setStatus("Paused. Click Resume to continue.", "busy", "Paused");
  } else {
    recording.pauseAccum += performance.now() - recording.pauseStart;
    $("pauseLabel").textContent = "Pause";
    $("metricEou").textContent = "Listening";
    setStatus("Listening…", "live", "Live");
    if (!vizRaf) drawVisualizer();
  }
}

function liveAutoStep(rec) {
  if (rec.busy || rec.done || rec.step >= LID_AT.length) return;
  const [sec, minP] = LID_AT[rec.step];
  const n = recAudio.reduce((a, c) => a + c.length, 0);
  if (n < sec * 16000) return;
  rec.busy = true;
  const buf = new Float32Array(n);
  let k = 0; for (const c of recAudio) { buf.set(c, k); k += c.length; }
  detectHiEn(buf, sec).then(r => {
    rec.busy = false;
    if (!r) return;
    rec.step++;
    const threshold = Math.min(minP, settings.lidMinP / 100);
    if (r.relP >= threshold && r.pick !== rec.lang && (!rec.confirmed || r.relP >= 0.8)) {
      rec.lang = r.pick; rec.confirmed = true; setLastLang(r.pick); switchLivePack(rec, r);
    } else if (r.pick === rec.lang && r.relP >= threshold) {
      rec.confirmed = true; setLastLang(r.pick);
    }
  });
}

async function switchLivePack(rec, r) {
  const pk = MODEL_OF_LANG[r.pick];
  setStatus(`Switching to ${LANG_LABEL[resolveLangCode(r.pick)]} (${Math.round(r.relP * 100)}%)…`, "busy", "Switching");
  await ensurePack(pk);
  if (fileMode || rec.cleared) return;
  const live = recording?.rec === rec;
  const langCode = resolveLangCode(r.pick);
  worker.postMessage({ type: "replay", file: PACKS[pk].file, lang: langCode, beam: Number(settings.beam), lowCpu: !!settings.lowCpu, chunks: recAudio.map(c => c.slice()), finish: !live });
  setStatus(live ? `Listening… switched to ${LANG_LABEL[langCode]}` : `Done (${LANG_LABEL[langCode]})`, live ? "live" : "ready", live ? "Live" : "Ready");
}

function stopMic() {
  const r = recording; if (!r) return;
  recording = null;
  if (r.rec) r.rec.done = true;
  closeMic(r);
  worker.postMessage({ type: "stop" });
  updateTelemetry();

  const totalLen = recAudio.reduce((a, c) => a + c.length, 0);
  lastDurationSec = totalLen / 16000;
  if (totalLen > 0) {
    lastAudioPcm = new Float32Array(totalLen);
    let k = 0; for (const c of recAudio) { lastAudioPcm.set(c, k); k += c.length; }
    lastAudioPeaks = computeWaveformPeaks(lastAudioPcm, 110);
    lastWavBlob = encodeWav(recAudio);
    recAudio = []; // Free duplicate raw chunk buffers immediately!
    $("btnSaveWav").hidden = false;
    const pi = paras.indexOf(r.rec.para);
    if (pi >= 0) {
      const url = URL.createObjectURL(lastWavBlob);
      paraSrc[pi] = url;
      loadMediaIntoPlayer(url, false, pi);
    }
  }

  $("btnRecord").classList.remove("recording");
  $("recLabel").textContent = "Record";
  $("recIcon").innerHTML = `<circle cx="12" cy="12" r="7"/>`;
  $("btnPause").hidden = true;
  $("dbMeter").textContent = "-- dBFS";
  $("metricEou").textContent = "Idle";
  setBusy(false);
  setStatus(`Recording stopped (${lastDurationSec.toFixed(1)}s). Click waveform or any word to play!`, "ready", "Ready");
  drawVisualizer();
}

function encodeWav(chunks) {
  const n = chunks.reduce((a, c) => a + c.length, 0);
  const b = new DataView(new ArrayBuffer(44 + 2 * n));
  const ws = (o, s) => [...s].forEach((ch, i) => b.setUint8(o + i, ch.charCodeAt(0)));
  ws(0, "RIFF"); b.setUint32(4, 36 + 2 * n, true); ws(8, "WAVEfmt "); b.setUint32(16, 16, true);
  b.setUint16(20, 1, true); b.setUint16(22, 1, true); b.setUint32(24, 16000, true); b.setUint32(28, 32000, true);
  b.setUint16(32, 2, true); b.setUint16(34, 16, true); ws(36, "data"); b.setUint32(40, 2 * n, true);
  let o = 44;
  for (const c of chunks) for (const v of c) { b.setInt16(o, Math.max(-1, Math.min(1, v)) * 32767, true); o += 2; }
  return new Blob([b], { type: "audio/wav" });
}

// -------------------- File Decoding (Low peak RAM — avoids redundant buffer copy) --------------------
async function decodeAudioTo16k(file) {
  let rawBuf = await file.arrayBuffer();
  // When Audio Boost / Denoise is enabled, run highpass=80Hz + afftdn + loudnorm via local bundled FFmpeg!
  if (settings.cleanAudio && settings.ffmpeg && serverInfo?.ffmpeg) {
    setStatus(`Cleaning & boosting ${esc(file.name)} via FFmpeg (highpass + denoise + loudnorm)…`, "busy", "Cleaning");
    const resp = await fetch("/api/convert", {
      method: "POST",
      headers: { "X-Filename": file.name, "X-Clean-Audio": "1" },
      body: rawBuf,
    });
    rawBuf = null;
    if (!resp.ok) { let msg = "FFmpeg denoise failed"; try { msg = (await resp.json()).error || msg; } catch {} throw new Error(msg); }
    const wavBuf = await resp.arrayBuffer();
    const tmp = new AudioContext(); const dec = await tmp.decodeAudioData(wavBuf); tmp.close();
    return dec.getChannelData(0).slice();
  }
  try {
    const tmp = new AudioContext();
    const fallbackBuf = (settings.ffmpeg && serverInfo?.ffmpeg) ? rawBuf.slice(0) : null;
    let dec;
    try {
      dec = await tmp.decodeAudioData(rawBuf);
    } catch (e) {
      tmp.close();
      rawBuf = fallbackBuf;
      throw e;
    }
    tmp.close();
    rawBuf = null;
    const off = new OfflineAudioContext(1, Math.max(1, Math.ceil(dec.duration * 16000)), 16000);
    const s = off.createBufferSource(); s.buffer = dec; s.connect(off.destination); s.start();
    return (await off.startRendering()).getChannelData(0).slice();
  } catch {
    if (!rawBuf || !settings.ffmpeg || !serverInfo?.ffmpeg) throw new Error("Browser could not decode this format. Enable FFmpeg fallback.");
    setStatus(`Converting ${esc(file.name)} via local FFmpeg…`, "busy", "Converting");
    const resp = await fetch("/api/convert", { method: "POST", headers: { "X-Filename": file.name }, body: rawBuf });
    rawBuf = null;
    if (!resp.ok) { let msg = "FFmpeg failed"; try { msg = (await resp.json()).error || msg; } catch {} throw new Error(msg); }
    const wavBuf = await resp.arrayBuffer();
    const tmp = new AudioContext(); const dec = await tmp.decodeAudioData(wavBuf); tmp.close();
    return dec.getChannelData(0).slice();
  }
}

async function resolveLanguageForAudio(audio, overrideLang = null) {
  const mode = overrideLang || settings.langMode;
  if (mode !== "auto") return { packKey: MODEL_OF_LANG[mode], langCode: mode, detected: null };
  const r = await detectHiEn(audio, 25);
  if (r) { const lc = resolveLangCode(r.pick); setLastLang(r.pick); return { packKey: MODEL_OF_LANG[r.pick], langCode: lc, detected: r }; }
  const fb = getLastLang();
  return { packKey: MODEL_OF_LANG[fb], langCode: resolveLangCode(fb), detected: null };
}

async function runPcmTranscription(pcm, labelName = "audio") {
  setBusy(true);
  lastAudioSecForJob = pcm.length / 16000;
  startJobTimer();
  setProgress(true, `Detecting language for ${labelName}…`, 0.08);
  const { packKey, langCode, detected } = await resolveLanguageForAudio(pcm);
  await ensurePack(packKey);
  setStatus(detected
    ? `Detected ${LANG_LABEL[langCode]} (${Math.round(detected.relP * 100)}%). Transcribing…`
    : `Transcribing ${esc(labelName)} (${LANG_LABEL[langCode]})…`, "busy", "Working");
  const copy = pcm.slice();
  worker.postMessage({ type: "file", jobId: "main", file: PACKS[packKey].file, lang: langCode, beam: Number(settings.beam), x: copy }, [copy.buffer]);
}

async function transcribeSingleFile(file) {
  if (!ready) return;
  if (recording) stopMic();
  fileMode = true;
  lastFileObj = file;
  clearTranscript(false);
  $("btnSaveWav").hidden = true;
  const isVideo = file.type.startsWith("video") || /\.(mp4|mkv|webm|mov|avi)$/i.test(file.name);
  const url = URL.createObjectURL(file);
  loadMediaIntoPlayer(url, isVideo, 0);
  paraSrc[0] = url;

  setBusy(true);
  lastDecodeSec = 0;
  const decT0 = performance.now();
  setProgress(true, `Decoding ${file.name}…`, 0.05);
  try {
    const pcm = await decodeAudioTo16k(file);
    lastDecodeSec = (performance.now() - decT0) / 1000;
    lastAudioPcm = pcm;
    lastAudioPeaks = computeWaveformPeaks(pcm, 110);
    $("recTimer").textContent = formatTimer((pcm.length / 16000) * 1000);
    drawVisualizer();
    await runPcmTranscription(pcm, file.name);
  } catch (err) {
    setBusy(false); setProgress(false);
    setStatus("Decode error: " + esc(err.message), "err", "Error");
    toast("Error: " + err.message, 4000);
  }
}

async function rerunLastAudio() {
  if (!ready || !lastAudioPcm) { toast("No audio loaded to re-run"); return; }
  const keepBatchId = openedBatchId;
  clearTranscript(false);
  openedBatchId = keepBatchId; updateBatchReturnBanner();
  try {
    await runPcmTranscription(lastAudioPcm, lastFileObj ? lastFileObj.name : "recording");
    toast("Re-running with " + (settings.langMode === "auto" ? "Auto" : LANG_LABEL[settings.langMode]) + ` · B${settings.beam}`);
  } catch (err) {
    setBusy(false); setProgress(false);
    toast("Re-run error: " + err.message, 3500);
  }
}

// -------------------- Burn-in Subtitles Video Export --------------------
async function burnSubtitlesToMp4() {
  if (!lastFileObj || !serverInfo?.ffmpeg) { toast("Upload a video file first (FFmpeg required)"); return; }
  const srt = wordsToSrt(paras.flat());
  if (!srt.trim()) { toast("No transcript subtitles to burn"); return; }

  setBusy(true);
  setProgress(true, "Burning subtitles into MP4 via local FFmpeg…", 0.5);
  setStatus("Rendering subtitled MP4 video via FFmpeg (please wait)…", "busy", "Burning");
  try {
    const fd = new FormData();
    fd.append("video", lastFileObj, lastFileObj.name);
    fd.append("srt", srt);
    fd.append("fontSize", String(settings.burnSize));
    fd.append("marginV", String(settings.burnMargin));
    fd.append("fontColor", settings.burnColor || "#ffffff");
    fd.append("boxMode", settings.burnBox || "outline");
    fd.append("position", settings.burnPos || "bottom");
    fd.append("fontName", settings.burnFont || "Noto Sans Devanagari");
    const resp = await fetch("/api/burn-subs", { method: "POST", body: fd });
    if (!resp.ok) { let msg = "Burn failed"; try { msg = (await resp.json()).error || msg; } catch {} throw new Error(msg); }
    const blob = await resp.blob();
    downloadBlob(blob, baseName(lastFileObj.name) + "-subtitled.mp4");
    toast("Subtitled MP4 downloaded!");
    setStatus("Burn-in MP4 complete!", "ready", "Ready");
  } catch (err) {
    setStatus("Burn error: " + esc(err.message), "err", "Error");
    toast("Burn error: " + err.message, 4500);
  } finally {
    setProgress(false);
    setBusy(false);
  }
}

// -------------------- Batch Queue (Per-file Lang, Progress, Retry, Merge, ZIP) --------------------
function addBatchFiles(files) {
  for (const f of files) {
    batchItems.push({
      id: "b" + (++batchJobSeq),
      file: f,
      langOverride: "global", // global | auto | hi | hi-Deva | en
      status: "queued",
      progress: 0,
      lang: null,
      rtf: null,
      elapsedSec: 0,
      durationSec: 0,
      words: [],
      text: "",
      error: null,
    });
  }
  renderBatchList();
  switchView("batch");
}

function renderBatchList() {
  const list = $("batchList");
  const doneItems = batchItems.filter(it => it.status === "done");
  $("batchCountBadge").textContent = batchItems.length ? `(${batchItems.length})` : "";
  $("btnBatchStart").disabled = !ready || batchRunning || !batchItems.some(it => it.status === "queued");
  const ovBar = $("batchOverallBar");
  if (ovBar) {
    if (!batchItems.length) { ovBar.hidden = true; }
    else {
      const totDone = doneItems.length;
      const totElapsed = doneItems.reduce((a, x) => a + (x.elapsedSec || 0), 0);
      const avg = totDone ? totElapsed / totDone : 0;
      const rem = batchItems.filter(x => x.status === "queued" || x.status === "running").length;
      const eta = (batchRunning && avg > 0 && rem > 0) ? ` · ETA ~${Math.round(avg * rem)}s` : "";
      ovBar.textContent = `${totDone} / ${batchItems.length} files · Total: ${totElapsed.toFixed(1)}s${eta}`;
      ovBar.hidden = false;
    }
  }
  $("btnBatchRerunAll").disabled = !ready || batchRunning || !batchItems.some(it => (it.status === "done" || it.status === "error") && it.file);
  $("btnBatchClear").disabled = batchRunning || !batchItems.length;
  $("btnBatchExportAll").disabled = !doneItems.length;
  $("btnBatchZip").disabled = !doneItems.length;
  $("btnBatchMerge").disabled = !doneItems.length;

  const q = batchSearchQuery.trim().toLowerCase();
  const visible = batchItems.filter(it => {
    if (batchFilter !== "all" && it.status !== batchFilter) return false;
    if (!q) return true;
    const nm = (it.label || it.file?.name || "").toLowerCase();
    const tx = (it.text || "").toLowerCase();
    return nm.includes(q) || tx.includes(q);
  });

  if (!batchItems.length) {
    list.innerHTML = `<div style="text-align:center;color:var(--text-3);padding:24px;font-size:13px;">No files in queue yet. Add multiple audio or video files above!</div>`;
    return;
  }
  if (!visible.length) {
    list.innerHTML = `<div style="text-align:center;color:var(--text-3);padding:24px;font-size:13px;">No batch items match your search/filter.</div>`;
    return;
  }
  list.innerHTML = visible.map(it => {
    const pct = it.status === "done" ? 100 : Math.round((it.progress || 0) * 100);
    const displayName = it.label || it.file?.name || "Audio";
    const meta = it.status === "done"
      ? `${it.lang || "?"} · ${(it.rtf ? (1 / it.rtf).toFixed(1) : "—")}× RT · took ${(it.elapsedSec || 0).toFixed(1)}s · ${it.durationSec.toFixed(1)}s audio · ${it.words.length} words`
      : it.status === "running"
        ? `Transcribing… ${pct}%`
        : it.status === "error"
          ? esc(it.error || "Error")
          : `${it.file ? (it.file.size / 1e6).toFixed(2) + " MB" : "saved"} · waiting`;
    const isDone = it.status === "done";
    const isOpen = isDone && expandedBatchIds.has(it.id);
    const previewTxt = isOpen ? (it.text || wordsToText(it.words || [])) : "";
    return `<div class="batch-item ${isOpen ? "expanded" : ""}">
      <div class="batch-item-info ${isDone ? "clickable" : ""}" ${isDone ? `onclick="window._toggleBatchPreview('${it.id}')" title="Click to ${isOpen ? "hide" : "view"} transcript"` : ""}>
        <div class="batch-item-name">${isDone ? `<span class="batch-chev">${isOpen ? "▾" : "▸"}</span> ` : ""}${esc(displayName)}${isDone && !isOpen ? ` <span class="batch-tap-hint">· Click to view</span>` : ""}</div>
        <div class="batch-item-meta">${meta}</div>
        <div class="batch-prog-track"><div class="batch-prog-fill" style="width:${pct}%"></div></div>
      </div>
      <select class="glass-select batch-lang-sel" onchange="window._setBatchLang('${it.id}', this.value)" ${it.status === "running" ? "disabled" : ""}>
        <option value="global" ${it.langOverride === "global" ? "selected" : ""}>Global</option>
        <option value="auto" ${it.langOverride === "auto" ? "selected" : ""}>Auto</option>
        <option value="hi" ${it.langOverride === "hi" ? "selected" : ""}>hi (HI+EN)</option>
        <option value="hi-Deva" ${it.langOverride === "hi-Deva" ? "selected" : ""}>hi-Deva</option>
        <option value="en" ${it.langOverride === "en" ? "selected" : ""}>English</option>
      </select>
      <span class="batch-badge ${it.status}">${it.status}</span>
      <div class="dock-group">
        <button class="btn btn-sm" onclick="window._renameBatchItem('${it.id}')" title="Rename label for exports">✎</button>
        ${isDone ? `<button class="btn btn-sm ${isOpen ? "active" : ""}" onclick="window._toggleBatchPreview('${it.id}')">${isOpen ? "Hide" : "View"}</button><button class="btn btn-sm" onclick="window._openBatchItem('${it.id}')">Open</button>${it.file ? `<button class="btn btn-sm" onclick="window._rerunBatchItem('${it.id}')" ${batchRunning ? "disabled" : ""} title="Re-transcribe this file with current language & Beam">↻ Re-run</button>` : ""}<button class="btn btn-sm" onclick="window._dlBatchTxt('${it.id}')">.TXT</button><button class="btn btn-sm" onclick="window._dlBatchSrt('${it.id}')">.SRT</button>` : ""}
        ${it.status === "queued" && it.file ? `<button class="btn btn-sm" onclick="window._rerunBatchItem('${it.id}')" ${!ready || batchRunning ? "disabled" : ""} title="Run just this file">▶ Run</button>` : ""}
        ${it.status === "error" && it.file ? `<button class="btn btn-sm" onclick="window._rerunBatchItem('${it.id}')" ${!ready || batchRunning ? "disabled" : ""}>↻ Retry</button>` : ""}
        ${!batchRunning ? `<button class="btn btn-sm btn-danger" onclick="window._removeBatchItem('${it.id}')">✕</button>` : ""}
      </div>
      ${isOpen ? `<div class="batch-preview">
        <div class="batch-preview-text">${previewTxt ? esc(previewTxt) : '<span style="color:var(--text-3);">(Empty transcript)</span>'}</div>
        <div class="batch-preview-actions">
          <button class="btn btn-sm" onclick="window._copyBatchTxt('${it.id}')">⧉ Copy</button>
          <button class="btn btn-sm" onclick="window._openBatchItem('${it.id}')">Open in Studio</button>
          ${it.file ? `<button class="btn btn-sm" onclick="window._rerunBatchItem('${it.id}')" ${batchRunning ? "disabled" : ""}>↻ Re-run</button>` : ""}
          <button class="btn btn-sm" onclick="window._toggleBatchPreview('${it.id}')">▴ Hide</button>
        </div>
      </div>` : ""}
    </div>`;
  }).join("");
}

async function processSingleBatchItem(it) {
  it.status = "running"; it.progress = 0; it.error = null;
  renderBatchList();
  try {
    const pcm = await decodeAudioTo16k(it.file);
    const ov = it.langOverride === "global" ? null : it.langOverride;
    const { packKey, langCode } = await resolveLanguageForAudio(pcm, ov);
    await ensurePack(packKey);
    const done = await new Promise((resolve, reject) => {
      batchResolvers[it.id] = {
        words: [],
        resolve: res => { it.words = batchResolvers[it.id].words; resolve(res); },
        reject,
        onProgress: (p, l) => { it.progress = p; it.lang = l; renderBatchList(); },
      };
      worker.postMessage({ type: "file", jobId: it.id, file: PACKS[packKey].file, lang: langCode, beam: Number(settings.beam), x: pcm }, [pcm.buffer]);
    });
    it.status = "done"; it.progress = 1; it.lang = done.lang; it.rtf = done.rtf; it.elapsedSec = done.elapsedSec; it.durationSec = done.durationSec;
    it.text = applyDictionaryRules(wordsToText(it.words));
    if (window.TinySmart) {
      if (TinySmart.cfg.voiceCmd) it.text = TinySmart.applyVoiceCommands(it.text);
      if (TinySmart.cfg.numFormat) it.text = TinySmart.formatNumbersUrls(it.text);
    }
    saveBatchSession();
  } catch (err) {
    it.status = "error"; it.error = err.message;
  }
  renderBatchList();
  updateBatchReturnBanner();
}

async function runBatchQueue(onlyId = null) {
  if (batchRunning || !ready) return;
  batchRunning = true;
  renderBatchList();
  for (const it of batchItems) {
    if (onlyId !== null) {
      if (it.id !== onlyId) continue;
    } else if (it.status !== "queued") {
      continue;
    }
    await processSingleBatchItem(it);
  }
  batchRunning = false;
  renderBatchList();
  toast(onlyId !== null ? "File re-run completed!" : "Batch queue finished!");
}

window._setBatchLang = (id, v) => { const it = batchItems.find(x => x.id === id); if (it) it.langOverride = v; };
window._retryBatchItem = id => { window._rerunBatchItem(id); };
window._rerunBatchItem = id => {
  if (batchRunning || !ready) { toast("Wait for current job to finish"); return; }
  const it = batchItems.find(x => x.id === id); if (!it) return;
  it.status = "queued"; it.progress = 0; it.error = null;
  renderBatchList();
  runBatchQueue(id);
};
window._openBatchItem = id => {
  const it = batchItems.find(x => x.id === id); if (!it) return;
  clearTranscript(false);
  openedBatchId = it.id;
  lastFileObj = it.file || null;
  lastAudioPcm = null;
  lastAudioPeaks = null;
  fileMode = !!it.file;
  paras = [it.words.slice()];
  editedText = it.words?.length ? null : (it.text || "");
  if (it.file) {
    const url = URL.createObjectURL(it.file);
    paraSrc = [url];
    const isVideo = it.file.type.startsWith("video") || /\.(mp4|mkv|webm|mov)$/i.test(it.file.name);
    loadMediaIntoPlayer(url, isVideo, 0);
  } else {
    paraSrc = [null];
  }
  lastLangUsed = it.lang; lastSpeedRtf = it.rtf ? 1 / it.rtf : null; lastDurationSec = it.durationSec;
  $("metricSpeed").textContent = lastSpeedRtf ? `${lastSpeedRtf.toFixed(1)}× RT` : "—";
  $("btnRerun").disabled = true;
  updateBatchReturnBanner();
  renderTranscript(); switchView("studio");
  if (it.file) {
    // Lazily decode PCM in background so waveform & Studio ↻ Re-run work for opened batch item!
    decodeAudioTo16k(it.file).then(pcm => {
      if (openedBatchId !== it.id || lastFileObj !== it.file) return;
      lastAudioPcm = pcm;
      lastAudioPeaks = computeWaveformPeaks(pcm, 110);
      lastDurationSec = pcm.length / 16000;
      $("btnRerun").disabled = !ready || busyFlag;
      drawVisualizer();
    }).catch(() => {});
  }
};
window._renameBatchItem = id => {
  const it = batchItems.find(x => x.id === id); if (!it) return;
  const cur = it.label || it.file?.name || "";
  const next = prompt("Rename label (used for .TXT / .SRT / .ZIP export):", cur);
  if (next && next.trim()) { it.label = next.trim(); saveBatchSession(); renderBatchList(); updateBatchReturnBanner(); toast("Renamed!"); }
};
window._dlBatchTxt = id => { const it = batchItems.find(x => x.id === id); if (it) downloadBlob(new Blob([it.text], { type: "text/plain;charset=utf-8" }), baseName(it.label || it.file?.name || "audio") + ".txt"); };
window._dlBatchSrt = id => { const it = batchItems.find(x => x.id === id); if (it) downloadBlob(new Blob([wordsToSrt(it.words)], { type: "text/plain;charset=utf-8" }), baseName(it.label || it.file?.name || "audio") + ".srt"); };
window._toggleBatchPreview = id => {
  if (expandedBatchIds.has(id)) expandedBatchIds.delete(id);
  else expandedBatchIds.add(id);
  renderBatchList();
};
window._copyBatchTxt = async id => {
  const it = batchItems.find(x => x.id === id); if (!it) return;
  const txt = it.text || wordsToText(it.words || []);
  try { await navigator.clipboard.writeText(txt); toast("Transcript copied!"); }
  catch { toast("Copy failed"); }
};
window._removeBatchItem = id => { if (openedBatchId === id) { openedBatchId = null; updateBatchReturnBanner(); } expandedBatchIds.delete(id); batchItems = batchItems.filter(x => x.id !== id); renderBatchList(); };

async function exportBatchZip() {
  const doneItems = batchItems.filter(it => it.status === "done");
  if (!doneItems.length) return;
  const files = [];
  for (const it of doneItems) {
    const stem = baseName(it.label || it.file?.name || "audio");
    files.push({ name: stem + ".txt", content: it.text });
    files.push({ name: stem + ".srt", content: wordsToSrt(it.words) });
  }
  try {
    const resp = await fetch("/api/zip", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ files }) });
    if (!resp.ok) throw new Error("ZIP export failed");
    downloadBlob(await resp.blob(), timestampName("batch.zip"));
    toast("Batch ZIP downloaded!");
  } catch (err) { toast("ZIP error: " + err.message, 3500); }
}

function mergeBatchAll() {
  const doneItems = batchItems.filter(it => it.status === "done");
  if (!doneItems.length) return;
  const merged = doneItems.map(it => `=== ${it.file.name} (${it.lang || "?"}) ===\n${it.text}`).join("\n\n");
  clearTranscript(false);
  editedText = merged;
  transcriptView = "edit";
  document.querySelectorAll("[data-tview]").forEach(b => b.classList.toggle("active", b.dataset.tview === "edit"));
  renderTranscript();
  switchView("studio");
  toast(`Merged ${doneItems.length} transcripts into Studio!`);
}

// -------------------- Transcript Formatting, SRT, VTT, LRC, MD --------------------
function wordsToText(ws) {
  let s = "";
  for (let i = 0; i < ws.length; i++) {
    const w = ws[i];
    if (w.text === "\n" || w.text === "\n\n") { s += w.text; continue; }
    if (i && !w.join && s && !s.endsWith("\n")) s += " ";
    s += w.text;
  }
  return s.trim();
}
function fullPlainText(withRoman = false) {
  const raw = editedText !== null ? editedText : paras.map(p => wordsToText(p)).filter(Boolean).join("\n\n");
  return withRoman ? devanagariToRoman(raw) : raw;
}
function buildSegments(allParas) {
  const maxChars = Number(settings.srtChars) || 42;
  const maxDur = Number(settings.srtDur) || 5;
  const segs = [];
  for (let pi = 0; pi < allParas.length; pi++) {
    const ws = allParas[pi];
    let cur = [];
    let chars = 0;
    const flush = () => {
      if (cur.length) {
        segs.push({ pi, words: cur, start: cur[0].start || 0, end: cur[cur.length - 1].end || 0, rawRef: cur });
        cur = []; chars = 0;
      }
    };
    for (const w of ws) {
      if (w.text === "\n" || w.text === "\n\n") { flush(); continue; }
      const nextLen = chars + (cur.length ? 1 : 0) + w.text.length;
      const curDur = cur.length ? ((w.end || 0) - (cur[0].start || 0)) : 0;
      if (cur.length && (nextLen > maxChars || curDur > maxDur)) flush();
      cur.push(w);
      chars += (cur.length > 1 ? 1 : 0) + w.text.length;
      if (/[.!?।？！۔]$/.test(w.text)) flush();
    }
    flush();
  }
  return segs;
}
function fmtSrtTime(sec, sep = ",") {
  const ms = Math.max(0, Math.round(sec * 1000));
  const h = Math.floor(ms / 3600000), m = Math.floor((ms % 3600000) / 60000), s = Math.floor((ms % 60000) / 1000), r = ms % 1000;
  return `${String(h).padStart(2, "0")}:${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}${sep}${String(r).padStart(3, "0")}`;
}
function wordsToSrt(ws) {
  return buildSegments([ws]).map((s, i) => `${i + 1}\n${fmtSrtTime(s.start, ",")} --> ${fmtSrtTime(s.end, ",")}\n${displayWord(wordsToText(s.words))}\n`).join("\n");
}
function wordsToVtt(ws) {
  return "WEBVTT\n\n" + buildSegments([ws]).map(s => `${fmtSrtTime(s.start, ".")} --> ${fmtSrtTime(s.end, ".")}\n${displayWord(wordsToText(s.words))}\n`).join("\n");
}
function wordsToLrc(ws) {
  return buildSegments([ws]).map(s => {
    const t = Math.max(0, s.start);
    const mm = String(Math.floor(t / 60)).padStart(2, "0");
    const ss = String(Math.floor(t % 60)).padStart(2, "0");
    const cc = String(Math.floor((t * 100) % 100)).padStart(2, "0");
    return `[${mm}:${ss}.${cc}] ${displayWord(wordsToText(s.words))}`;
  }).join("\n");
}
function buildMarkdown() {
  const title = lastFileObj ? lastFileObj.name : "TinyASR Studio Transcript";
  const lines = [
    `# ${title}`,
    `- **Language:** ${lastLangUsed || settings.langMode}`,
    `- **Duration:** ${lastDurationSec.toFixed(1)}s`,
    `- **Date:** ${new Date().toLocaleString()}`,
    "",
    "---",
    "",
  ];
  const segs = buildSegments(paras);
  if (segs.length && editedText === null) {
    for (const s of segs) lines.push(`- \`${fmtSrtTime(s.start, ".").slice(3, 8)}\` ${displayWord(wordsToText(s.words))}`);
  } else {
    lines.push(fullPlainText(romanizeMode));
  }
  if (bookmarks.length) {
    lines.push("", "---", "", "## Highlights & Bookmarks", "");
    for (const b of bookmarks) {
      lines.push(`- ★ \`${fmtSrtTime(b.time, ".").slice(3, 8)}\` ${b.note || ""}`);
    }
  }
  return lines.join("\n");
}
function buildTimedText() {
  const segs = buildSegments(paras);
  if (!segs.length || editedText !== null) return fullPlainText(romanizeMode);
  return segs.map(s => `[${fmtSrtTime(s.start, ".").slice(3, 11)}] ${displayWord(wordsToText(s.words))}`).join("\n");
}

// -------------------- Undo / Redo (Edit Mode) --------------------
function pushUndoSnapshot(val) {
  if (editUndo.length && editUndo[editUndo.length - 1] === val) return;
  editUndo.push(val);
  if (editUndo.length > 60) editUndo.shift();
  editRedo = [];
}
function applyEditText(newText, msg = null) {
  pushUndoSnapshot(fullPlainText());
  editedText = newText;
  if (transcriptView !== "edit") {
    transcriptView = "edit";
    document.querySelectorAll("[data-tview]").forEach(b => b.classList.toggle("active", b.dataset.tview === "edit"));
  }
  renderTranscript();
  scheduleDraftSave();
  if (msg) toast(msg);
}

// -------------------- Smart Cleanup Tools --------------------
function removeFillers() {
  let t = fullPlainText();
  if (!t) return;
  const rx = /(^|[^\p{L}\p{N}_])(?:um+|uh+|er+m?|ah+|हाँ\s+मतलब|तो\s+मतलब|अच्छा\s+जी|मतलब)(?=$|[^\p{L}\p{N}_])[,.]?/giu;
  t = t.replace(rx, "$1 ").replace(/[ \t]{2,}/g, " ").replace(/\s+([.,!?।])/g, "$1").trim();
  applyEditText(t, "Fillers removed!");
}
function fixPunctuationSpacing() {
  let t = fullPlainText();
  if (!t) return;
  t = t.replace(/[ \t]{2,}/g, " ")
       .replace(/\s+([.,!?।;:])/g, "$1")
       .replace(/([.,!?।])([A-Za-z\u0900-\u097F])/g, "$1 $2")
       .replace(/(^|[.!?]\s+)([a-z])/g, (_, a, b) => a + b.toUpperCase())
       .trim();
  applyEditText(t, "Spacing & punctuation cleaned!");
}
function swapDandaPeriod() {
  let t = fullPlainText();
  if (!t) return;
  const hasDanda = t.includes("।");
  t = hasDanda ? t.replace(/।/g, ".") : t.replace(/\.(\s|$)/g, "।$1");
  applyEditText(t, hasDanda ? "Converted । → ." : "Converted . → ।");
}

// -------------------- Transcript Rendering & Search Jump --------------------
let currentMatchElements = [];
function renderWordSpans(ws, pi, extraClass = "", matchCounter) {
  const q = searchQuery.trim().toLowerCase();
  const click = pi !== undefined && !!paraSrc[pi];
  const html = ws.map((w, i) => {
    if (w.text === "\n" || w.text === "\n\n") return w.text;
    const shown = displayWord(w.text);
    const isMatch = q && (shown.toLowerCase().includes(q) || w.text.toLowerCase().includes(q));
    let mAttr = "";
    if (isMatch && matchCounter) { mAttr = `data-midx="${matchCounter.n++}"`; }
    const cls = ["w", extraClass, click ? "click" : "", isMatch ? "match" : ""].filter(Boolean).join(" ");
    const data = click ? `data-t="${(w.start || 0).toFixed(2)}" data-p="${pi}"` : "";
    const prefix = (i && !w.join && ws[i - 1].text !== "\n" && ws[i - 1].text !== "\n\n") ? " " : "";
    return `${prefix}<span class="${cls}" ${data} ${mAttr}>${esc(shown)}</span>`;
  }).join("");
  return html;
}

function renderTranscript() {
  const box = $("transcriptBox");
  const allWords = paras.flat().filter(w => w.text !== "\n" && w.text !== "\n\n");
  const hasAny = allWords.length || openW.length || tail.length || (editedText && editedText.trim());
  $("metricWords").textContent = String(allWords.length + openW.length);
  $("btnUndo").hidden = transcriptView !== "edit";
  $("btnRedo").hidden = transcriptView !== "edit";
  updateExportButtons();

  if (!hasAny && transcriptView !== "edit") {
    box.innerHTML = `<div class="transcript-empty" id="emptyState">
      <div class="empty-icon"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" width="26" height="26"><path d="M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3Z"/><path d="M19 10v2a7 7 0 0 1-14 0v-2"/></svg></div>
      <div style="font-size:15px;font-weight:600;">Transcript यहाँ दिखेगा / Appears here</div>
      <div>Click <strong>Record</strong> (or press <kbd>Space</kbd>), or drop any audio/video file anywhere on the screen.</div>
    </div>`;
    $("searchCount").textContent = "";
    return;
  }

  if (transcriptView === "edit") {
    if (editedText === null) editedText = fullPlainText();
    box.innerHTML = `<textarea class="edit-area" id="editArea" placeholder="Edit your transcript here…"></textarea>`;
    const ta = $("editArea");
    ta.value = romanizeMode ? devanagariToRoman(editedText) : editedText;
    ta.addEventListener("input", () => {
      pushUndoSnapshot(editedText || "");
      editedText = ta.value;
      updateExportButtons();
      scheduleDraftSave();
    });
    $("searchCount").textContent = "";
    return;
  }

  const mc = { n: 0 };
  if (transcriptView === "segments") {
    const segs = buildSegments(paras);
    let html = segs.map((seg, si) => {
      const inner = renderWordSpans(seg.words, seg.pi, "", mc);
      return `<div class="seg-row" data-si="${si}">
        <span class="seg-time" data-t="${seg.start.toFixed(2)}" data-p="${seg.pi}">${fmtSrtTime(seg.start, ".").slice(3, 11)}</span>
        <div class="seg-text" id="segText_${si}">${inner}</div>
        <div class="seg-actions">
          <button class="mini-icon" title="Play line" onclick="window._playSeg(${seg.start.toFixed(2)}, ${seg.pi})">▶</button>
          <button class="mini-icon" title="Edit line" onclick="window._editSeg(${si})">✎</button>
          <button class="mini-icon" title="Copy line" onclick="window._copySeg(${si})">⧉</button>
        </div>
      </div>`;
    }).join("");
    if (openW.length || tail.length) {
      html += `<div class="seg-row"><span class="seg-time">LIVE</span><div class="seg-text">${renderWordSpans(openW, undefined, "open-word", mc)} ${renderWordSpans(tail, undefined, "tail-word", mc)}</div></div>`;
    }
    box.innerHTML = html;
  } else {
    const blocks = [];
    for (let pi = 0; pi < paras.length; pi++) {
      if (!paras[pi].length) continue;
      if (showInlineTimes) {
        blocks.push(buildSegments([paras[pi]]).map(s =>
          `<span class="seg-time" style="margin-right:6px;" data-t="${s.start.toFixed(2)}" data-p="${pi}">${fmtSrtTime(s.start, ".").slice(3, 8)}</span>${renderWordSpans(s.words, pi, "", mc)}`
        ).join("\n"));
      } else {
        blocks.push(renderWordSpans(paras[pi], pi, "", mc));
      }
    }
    let html = blocks.join("\n\n");
    if (openW.length) html += (html ? " " : "") + renderWordSpans(openW, undefined, "open-word", mc);
    if (tail.length) html += (html ? " " : "") + renderWordSpans(tail, undefined, "tail-word", mc);
    box.innerHTML = html;
  }

  currentMatchElements = [...box.querySelectorAll("[data-midx]")];
  // Rebuild O(log N) playback word cache once per render (not 4x/sec during playback!)
  const clickEls = box.querySelectorAll(".w.click");
  cachedWordEls = new Array(clickEls.length);
  cachedWordTimes = new Float32Array(clickEls.length);
  cachedWordParas = new Array(clickEls.length);
  for (let i = 0; i < clickEls.length; i++) {
    const el = clickEls[i];
    cachedWordEls[i] = el;
    cachedWordTimes[i] = parseFloat(el.dataset.t) || 0;
    cachedWordParas[i] = el.dataset.p;
  }
  activeWordEl = null;

  if (searchQuery.trim() && currentMatchElements.length) {
    searchMatchIdx = ((searchMatchIdx % currentMatchElements.length) + currentMatchElements.length) % currentMatchElements.length;
    highlightActiveMatch(false);
    $("searchCount").textContent = `${searchMatchIdx + 1}/${currentMatchElements.length}`;
  } else {
    $("searchCount").textContent = searchQuery.trim() ? "0" : "";
  }
  if (settings.autoScroll && followScroll && !searchQuery.trim()) box.scrollTop = box.scrollHeight;
}

function highlightActiveMatch(scroll = true) {
  currentMatchElements.forEach(el => el.classList.remove("match-cur"));
  const cur = currentMatchElements[searchMatchIdx];
  if (!cur) return;
  cur.classList.add("match-cur");
  if (scroll) cur.scrollIntoView({ block: "center", behavior: "smooth" });
  $("searchCount").textContent = `${searchMatchIdx + 1}/${currentMatchElements.length}`;
}

window._playSeg = (t, pi) => {
  if (!paraSrc[pi]) return;
  const pl = $("player");
  $("playerWrap").classList.add("show");
  if (pl.dataset.p !== String(pi)) { pl.src = paraSrc[pi]; pl.dataset.p = String(pi); pl.addEventListener("loadedmetadata", () => { pl.currentTime = t; pl.play(); }, { once: true }); }
  else { pl.currentTime = t; pl.play(); }
};
window._copySeg = async si => {
  const seg = buildSegments(paras)[si]; if (!seg) return;
  await navigator.clipboard.writeText(displayWord(wordsToText(seg.words)));
  toast("Segment copied!");
};
window._editSeg = si => {
  const seg = buildSegments(paras)[si]; if (!seg) return;
  const host = $(`segText_${si}`); if (!host) return;
  const curText = wordsToText(seg.words);
  host.innerHTML = `<input class="seg-edit" id="segInp_${si}" value="${esc(curText)}" />`;
  const inp = $(`segInp_${si}`);
  inp.focus();
  const commit = () => {
    const val = inp.value.trim();
    if (val && val !== curText) {
      const parts = val.split(/\s+/);
      const t0 = seg.start, t1 = Math.max(seg.end, t0 + 0.1);
      const newWords = parts.map((p, idx) => ({ text: p, start: t0 + ((t1 - t0) * idx) / parts.length, end: t0 + ((t1 - t0) * (idx + 1)) / parts.length }));
      const pArr = paras[seg.pi];
      const pos = pArr.indexOf(seg.rawRef[0]);
      if (pos >= 0) pArr.splice(pos, seg.rawRef.length, ...newWords);
    }
    renderTranscript();
    scheduleDraftSave();
  };
  inp.addEventListener("blur", commit);
  inp.addEventListener("keydown", e => { if (e.key === "Enter") inp.blur(); if (e.key === "Escape") renderTranscript(); });
};

function updateExportButtons() {
  const has = fullPlainText().trim().length > 0;
  ["btnCopy", "btnSaveHistory", "btnExpTxt", "btnExpSrt", "btnExpDualSrt", "btnExpVtt", "btnExpLrc", "btnExpMd", "btnExpJson", "btnBurnVideo"].forEach(id => $(id).disabled = !has);
  updateScriptHeatmap();
}

function removeLoadedMedia() {
  const pl = $("player");
  try { pl.pause(); } catch {}
  const oldSrc = pl.src;
  pl.removeAttribute("src");
  pl.load();
  pl.classList.remove("is-video", "user-hidden");
  if (oldSrc && oldSrc.startsWith("blob:")) URL.revokeObjectURL(oldSrc);

  paraSrc.forEach((u, i) => {
    if (u && u.startsWith("blob:")) {
      if (u !== oldSrc) URL.revokeObjectURL(u);
      paraSrc[i] = null;
    }
  });

  lastFileObj = null;
  lastAudioPcm = null;
  lastAudioPeaks = null;
  lastWavBlob = null;
  lastDurationSec = 0;
  fileMode = false;
  openedBatchId = null;
  updateBatchReturnBanner();

  $("playerWrap").classList.remove("show");
  $("gpToggleVideo").hidden = true;
  $("btnBurnVideo").hidden = true;
  $("btnSaveWav").hidden = true;
  $("btnRerun").disabled = true;
  $("recTimer").textContent = "00:00.0";
  $("dbMeter").textContent = "-- dBFS";
  $("gpTime").textContent = "00:00 / 00:00";
  $("gpSeek").value = "0";
  $("lidBars").hidden = true;

  drawVisualizer();
  renderTranscript();
  setStatus("Uploaded media removed. Ready for a new recording or file.", "ready", "Ready");
  toast("Video / Audio removed!");
}

function clearTranscript(showToastMsg = true) {
  if (recording?.rec) recording.rec.cleared = true;
  if (window.TinySmart?.speaking) { TinySmart.stopSpeak(); const rb = $("btnReadAloud"); if (rb) rb.textContent = "🔊 Read"; }
  openedBatchId = null; updateBatchReturnBanner();
  paraSrc.forEach(u => { if (u && u.startsWith("blob:") && u !== $("player").src) URL.revokeObjectURL(u); });
  paras = [[]]; paraSrc = [null]; openW = []; tail = []; editedText = null; editUndo = []; editRedo = [];
  lastSpeedRtf = null; $("metricSpeed").textContent = "—"; $("lidBars").hidden = true;
  renderTranscript(); updateTeleprompter();
  if (showToastMsg) toast("Transcript cleared");
}

// -------------------- Teleprompter / Live Caption Mode --------------------
function updateTeleprompter() {
  if ($("teleprompterOverlay").hidden) return;
  const txt = fullPlainText(romanizeMode);
  const tailPart = [...openW, ...tail].map(w => displayWord(w.text)).join(" ");
  const full = [txt, tailPart].filter(Boolean).join(" ").trim();
  $("tpText").textContent = full ? full.slice(-360) : "Waiting for speech… / बोलना शुरू करें…";
  $("tpText").scrollTop = $("tpText").scrollHeight;
  $("tpStatus").textContent = recording ? "● LIVE CAPTION" : "CAPTION PREVIEW";
}

// -------------------- Transcript Insights / Stats Modal --------------------
function openStatsModal() {
  const text = fullPlainText();
  const words = text.split(/\s+/).filter(Boolean);
  const charAll = text.length;
  const charNoSpace = text.replace(/\s+/g, "").length;
  const sentences = text.split(/[.!?।？！]+/).filter(s => s.trim().length > 0).length;
  const durMin = Math.max(0.01, lastDurationSec / 60);
  const wpm = lastDurationSec > 0 ? Math.round(words.length / durMin) : 0;
  const readMin = Math.max(1, Math.ceil(words.length / 200));

  // Speaking vs Silence ratio from word timestamps
  let speakSec = 0;
  for (const w of paras.flat()) if (w.start != null && w.end != null && w.end > w.start) speakSec += (w.end - w.start);
  const silenceSec = Math.max(0, lastDurationSec - speakSec);

  // Script breakdown (Devanagari vs Latin)
  let deva = 0, latin = 0;
  for (const ch of text) { if (/[\u0900-\u097F]/.test(ch)) deva++; else if (/[A-Za-z]/.test(ch)) latin++; }
  const totalScript = Math.max(1, deva + latin);
  const hiPct = Math.round((deva / totalScript) * 100);
  const enPct = Math.round((latin / totalScript) * 100);

  // Top repeated words
  const stop = new Set(["the","is","and","to","of","a","in","that","it","for","on","with","as","this","be","are","was","or","at","by","कि","के","का","की","है","हैं","में","से","को","पर","और","यह","वह","एक","तो","भी","नहीं","था","थे","थी","कर","हो"]);
  const freq = {};
  for (const w of words) {
    const k = w.toLowerCase().replace(/[.,!?।;:"'()]/g, "");
    if (k.length < 3 || stop.has(k)) continue;
    freq[k] = (freq[k] || 0) + 1;
  }
  const topWords = Object.entries(freq).sort((a, b) => b[1] - a[1]).slice(0, 8);

  $("statsBody").innerHTML = `
    <div class="stat-tile"><span>Total Words</span><strong>${words.length}</strong></div>
    <div class="stat-tile"><span>Speaking Speed</span><strong>${wpm} WPM</strong></div>
    <div class="stat-tile"><span>Characters / No Space</span><strong>${charAll} / ${charNoSpace}</strong></div>
    <div class="stat-tile"><span>Sentences / Read Time</span><strong>${sentences} · ~${readMin} min</strong></div>
    <div class="stat-tile"><span>Speaking / Silence</span><strong>${speakSec.toFixed(1)}s / ${silenceSec.toFixed(1)}s</strong></div>
    <div class="stat-tile"><span>Script Mix (HI / EN)</span><strong>${hiPct}% / ${enPct}%</strong></div>
    <div class="stat-tile stat-wide">
      <span>Top Repeated Words</span>
      <div class="top-words-wrap">${topWords.length ? topWords.map(([w, c]) => `<span class="top-word-chip">${esc(w)} ×${c}</span>`).join("") : `<small style="color:var(--text-3);">Not enough words yet</small>`}</div>
    </div>`;
  $("statsModal").classList.add("open");
}

// -------------------- Context Biasing Profiles --------------------
function renderContextProfiles() {
  const list = loadProfiles();
  const sel = $("ctxProfileSelect");
  const keep = sel.value;
  sel.innerHTML = `<option value="">— Select Saved Profile —</option>` + list.map((p, i) => `<option value="${i}">${esc(p.name)}</option>`).join("");
  if (keep !== "" && list[+keep]) sel.value = keep;
}

// -------------------- Pack Status & History --------------------
function renderPacksStatus() {
  const modelMap = {};
  if (serverInfo?.models) for (const m of serverInfo.models) modelMap[m.name] = m.mib;
  const rows = [
    { name: "Hindi Pack (hi, hi-Deva)", file: "hi-mr-ur.tzf.gz", ram: !!loaded[PACKS.hi.file] },
    { name: "English Pack (en)", file: "en-ru-uk.tzf.gz", ram: !!loaded[PACKS.en.file] },
    { name: "Silero VAD", file: "silero_vad.onnx.gz", ram: ready },
    { name: "tinylid (Auto HI/EN)", file: "tinylid.bin.gz", ram: !!lidLangs },
    { name: "tinypar (Paragraphs)", file: "tinypar.tpar.gz", ram: ready && settings.tinypar },
  ];
  $("packsStatusList").innerHTML = rows.map(r => `<div class="pack-card">
    <div><div class="pack-name">${esc(r.name)}</div><div class="pack-sub">${esc(r.file)} · ${modelMap[r.file] ?? "?"} MiB</div></div>
    <span class="batch-badge ${r.ram ? "done" : ""}">${r.ram ? "Loaded" : "Standby"}</span>
  </div>`).join("");
}

function renderHistory() {
  const items = loadHistory();
  $("historyCount").textContent = `${items.length} saved item${items.length === 1 ? "" : "s"}`;
  $("historyList").innerHTML = items.length ? items.map((it, idx) => `<div class="hist-item">
    <div class="hist-head"><span>${esc(it.date)} · ${esc(it.lang || "hi/en")}</span><span>${it.wordsCount} words</span></div>
    <div class="hist-preview">${esc(it.text)}</div>
    <div class="dock-group">
      <button class="btn btn-sm" onclick="window._loadHistory(${idx})">Restore</button>
      <button class="btn btn-sm" onclick="window._copyHistory(${idx})">Copy</button>
      <button class="btn btn-sm btn-danger" onclick="window._delHistory(${idx})">Delete</button>
    </div>
  </div>`).join("") : `<div style="text-align:center;color:var(--text-3);padding:24px;font-size:13px;">No saved transcripts yet.</div>`;
}
window._loadHistory = idx => { const it = loadHistory()[idx]; if (!it) return; clearTranscript(false); editedText = it.text; transcriptView = "edit"; document.querySelectorAll("[data-tview]").forEach(b => b.classList.toggle("active", b.dataset.tview === "edit")); renderTranscript(); closeDrawers(); toast("Restored from history"); };
window._copyHistory = async idx => { const it = loadHistory()[idx]; if (it) { await navigator.clipboard.writeText(it.text); toast("Copied!"); } };
window._delHistory = idx => { const items = loadHistory(); items.splice(idx, 1); saveHistory(items); renderHistory(); };

function baseName(n) { return String(n || "tinyasr").replace(/\.[^.]+$/, ""); }
function downloadBlob(blob, filename) { const a = document.createElement("a"); a.href = URL.createObjectURL(blob); a.download = filename; a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 1500); }
function timestampName(ext) {
  if (window.TinySmart && TinySmart.cfg.autoName) {
    const t = fullPlainText();
    if (t && t.trim().length >= 4) return TinySmart.suggestFilename(t, ext);
  }
  return `tinyasr-${new Date().toISOString().slice(0, 19).replace(/[T:]/g, "-")}.${ext}`;
}
function switchView(v) { document.querySelectorAll("[data-view]").forEach(b => b.classList.toggle("active", b.dataset.view === v)); $("viewStudio").classList.toggle("active", v === "studio"); $("viewBatch").classList.toggle("active", v === "batch"); }
function syncViewBtns() { document.querySelectorAll("[data-tview]").forEach(b => b.classList.toggle("active", b.dataset.tview === transcriptView)); }
function openDrawer(d, b) { closeDrawers(); $(d).classList.add("open"); $(b).classList.add("open"); }
function closeDrawers() { ["settingsDrawer", "historyDrawer"].forEach(id => $(id).classList.remove("open")); ["settingsBackdrop", "historyBackdrop"].forEach(id => $(id).classList.remove("open")); $("shortcutsModal").classList.remove("open"); $("statsModal").classList.remove("open"); $("compareModal").classList.remove("open"); $("summaryModal").classList.remove("open"); $("wifiSyncModal").classList.remove("open"); $("chaptersModal").classList.remove("open"); $("quoteCardModal").classList.remove("open"); $("globalSearchModal").classList.remove("open"); $("teleprompterOverlay").hidden = true; }

// -------------------- Event Binding --------------------
function bindEvents() {
  document.querySelectorAll("[data-view]").forEach(b => b.addEventListener("click", () => switchView(b.dataset.view)));
  document.querySelectorAll("#langSegmented .seg-btn").forEach(btn => {
    btn.addEventListener("click", () => {
      settings.langMode = btn.dataset.lang; saveSettings(); syncSettingsUI();
      if (settings.langMode === "auto") ensureLidReady();
      toast(`Language: ${settings.langMode === "auto" ? "Auto (HI/EN)" : LANG_LABEL[settings.langMode]}`);
    });
  });

  // Quick Fast / Best Beam pill
  $("btnBeamQuick").addEventListener("click", () => {
    settings.beam = Number(settings.beam) <= 1 ? 4 : 1;
    saveSettings(); syncSettingsUI();
    toast(settings.beam <= 1 ? "Fast Greedy Mode (Beam 1)" : "Best Accuracy Mode (Beam 4)");
  });

  // Primary Controls
  $("btnRecord").addEventListener("click", toggleRecord);
  $("btnPause").addEventListener("click", togglePause);
  $("btnRerun").addEventListener("click", rerunLastAudio);
  $("btnClear").addEventListener("click", () => clearTranscript(true));
  $("fileInput").addEventListener("change", () => { const f = $("fileInput").files[0]; if (f) transcribeSingleFile(f); $("fileInput").value = ""; });
  $("btnSaveWav").addEventListener("click", () => { if (lastWavBlob) downloadBlob(lastWavBlob, timestampName("wav")); });

  // Draft Restore / Dismiss
  $("btnRestoreDraft").addEventListener("click", () => {
    try {
      const d = JSON.parse(localStorage.getItem(STORAGE_DRAFT) || "null");
      if (d && d.text) {
        clearTranscript(false); editedText = d.text; lastDurationSec = d.durationSec || 0;
        transcriptView = "edit"; document.querySelectorAll("[data-tview]").forEach(b => b.classList.toggle("active", b.dataset.tview === "edit"));
        renderTranscript(); toast("Draft restored!");
      }
    } catch {}
    $("draftBanner").hidden = true;
  });
  $("btnDismissDraft").addEventListener("click", clearDraft);

  // Waveform Click-to-Seek
  $("visualizer").addEventListener("click", e => {
    const pl = $("player");
    if (!pl.duration || !isFinite(pl.duration) || recording) return;
    const rect = $("visualizer").getBoundingClientRect();
    const frac = Math.max(0, Math.min(1, (e.clientX - rect.left) / rect.width));
    pl.currentTime = frac * pl.duration;
    if (pl.paused) pl.play();
    syncGlassPlayer();
  });

  // Custom Glass Player Controls
  const pl = $("player");
  $("gpPlay").addEventListener("click", () => { if (pl.paused) pl.play(); else pl.pause(); });
  $("gpBack").addEventListener("click", () => { pl.currentTime = Math.max(0, (pl.currentTime || 0) - 5); });
  $("gpFwd").addEventListener("click", () => { pl.currentTime = Math.min(pl.duration || 0, (pl.currentTime || 0) + 5); });
  $("gpSeek").addEventListener("input", e => { if (pl.duration) pl.currentTime = (Number(e.target.value) / 1000) * pl.duration; });
  $("gpSpeed").addEventListener("change", e => { pl.playbackRate = Number(e.target.value) || 1; });
  $("gpLoop").addEventListener("click", () => { pl.loop = !pl.loop; syncGlassPlayer(); });
  $("gpToggleVideo").addEventListener("click", () => {
    const hidden = pl.classList.toggle("user-hidden");
    $("gpToggleVideo").textContent = hidden ? "Show Video" : "Hide Video";
  });
  $("gpMute").addEventListener("click", () => { pl.muted = !pl.muted; syncGlassPlayer(); });
  $("gpRemove").addEventListener("click", removeLoadedMedia);
  $("gpVol").addEventListener("input", e => { pl.volume = Number(e.target.value); pl.muted = pl.volume === 0; syncGlassPlayer(); });
  ["play", "pause", "loadedmetadata", "volumechange", "ended"].forEach(ev => pl.addEventListener(ev, syncGlassPlayer));
  pl.addEventListener("timeupdate", () => {
    syncGlassPlayer();
    const t = pl.currentTime;
    const pKey = pl.dataset.p;
    const n = cachedWordEls.length;
    if (!n) return;
    // Fast O(log N) binary search for active word
    let lo = 0, hi = n - 1, best = -1;
    while (lo <= hi) {
      const mid = (lo + hi) >> 1;
      if (cachedWordTimes[mid] <= t) { best = mid; lo = mid + 1; }
      else hi = mid - 1;
    }
    while (best >= 0 && cachedWordParas[best] !== pKey) best--;
    const nextEl = best >= 0 ? cachedWordEls[best] : null;
    if (nextEl !== activeWordEl) {
      if (activeWordEl) activeWordEl.classList.remove("now");
      if (nextEl) nextEl.classList.add("now");
      activeWordEl = nextEl;
    }
  });

  // Transcript Views & Toolbar Tools
  document.querySelectorAll("[data-tview]").forEach(b => b.addEventListener("click", () => {
    transcriptView = b.dataset.tview;
    document.querySelectorAll("[data-tview]").forEach(x => x.classList.toggle("active", x === b));
    renderTranscript();
  }));
  $("btnToggleTimestamps").addEventListener("click", () => { showInlineTimes = !showInlineTimes; $("btnToggleTimestamps").classList.toggle("active-toggle", showInlineTimes); renderTranscript(); });
  $("btnNewPara").addEventListener("click", () => { if (paras[paras.length - 1].length) { paras.push([]); paraSrc.push(null); renderTranscript(); toast("New paragraph"); } });
  $("btnHinglish").addEventListener("click", () => {
    romanizeMode = !romanizeMode;
    $("btnHinglish").classList.toggle("active-toggle", romanizeMode);
    renderTranscript(); updateTeleprompter();
    toast(romanizeMode ? "Roman Hinglish view ON" : "Original Devanagari view ON");
  });
  $("btnCleanMenu").addEventListener("click", () => { $("cleanupBar").hidden = !$("cleanupBar").hidden; $("replaceBar").hidden = true; });
  $("btnCloseCleanup").addEventListener("click", () => $("cleanupBar").hidden = true);
  $("btnAutoCap").addEventListener("click", () => {
    const cur = fullPlainText(); pushUndoSnapshot(cur);
    editedText = autoCapitalizeText(cur); transcriptView = "edit"; syncViewBtns(); renderTranscript(); toast("Auto-capitalized!");
  });
  $("btnRomanToDeva").addEventListener("click", () => {
    const cur = fullPlainText(); pushUndoSnapshot(cur);
    editedText = romanToDevanagariBasic(cur); transcriptView = "edit"; syncViewBtns(); renderTranscript(); toast("Converted Roman → Devanagari!");
  });
  $("btnRmCustomFillers").addEventListener("click", () => {
    const raw = $("customFillersInput").value.trim();
    settings.customFillers = raw; saveSettings();
    const list = raw.split(",").map(s => s.trim()).filter(Boolean);
    if (!list.length) { toast("Enter comma-separated words first"); return; }
    let txt = fullPlainText(); pushUndoSnapshot(txt);
    for (const w of list) {
      const esc = w.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
      const re = new RegExp(`(^|[^\\p{L}\\p{N}_])(${esc})(?=$|[^\\p{L}\\p{N}_])`, "giu");
      txt = txt.replace(re, "$1");
    }
    editedText = txt.replace(/[ \t]{2,}/g, " ").trim();
    transcriptView = "edit"; syncViewBtns(); renderTranscript(); toast(`Removed ${list.length} custom word(s)!`);
  });
  $("btnBookmarkNow").addEventListener("click", () => {
    const pl = $("player");
    const t = pl && pl.duration ? pl.currentTime : 0;
    const note = prompt(`Bookmark note at ${fmtSrtTime(t, ".").slice(3, 8)}:`, "");
    if (note === null) return;
    bookmarks.push({ time: t, note: note.trim() });
    bookmarks.sort((a, b) => a.time - b.time);
    renderBookmarksStrip();
    toast("★ Bookmark saved (included in .MD export)!");
  });
  $("btnTrimToggle").addEventListener("click", () => { $("trimBar").hidden = !$("trimBar").hidden; });
  $("btnCloseTrim").addEventListener("click", () => { $("trimBar").hidden = true; });
  $("btnTrimRun").addEventListener("click", async () => {
    if (!lastFileObj || !serverInfo?.ffmpeg) { toast("Upload an audio/video file first (FFmpeg required)"); return; }
    const parseSec = s => {
      const p = s.trim().split(":").map(Number);
      if (p.some(isNaN)) return NaN;
      return p.length === 2 ? p[0] * 60 + p[1] : p.length === 3 ? p[0] * 3600 + p[1] * 60 + p[2] : p[0];
    };
    const sSec = parseSec($("trimStartInput").value || "0");
    const eStr = $("trimEndInput").value.trim();
    const eSec = eStr ? parseSec(eStr) : "";
    if (isNaN(sSec) || (eStr && isNaN(eSec))) { toast("Use mm:ss format (e.g. 01:30)"); return; }
    setBusy(true); setProgress(true, "Trimming clip via local FFmpeg…", 0.35);
    try {
      const fd = new FormData();
      fd.append("audio", lastFileObj, lastFileObj.name);
      fd.append("startSec", String(sSec));
      if (eStr) fd.append("endSec", String(eSec));
      if (settings.cleanAudio) fd.append("clean", "1");
      const resp = await fetch("/api/trim", { method: "POST", body: fd });
      if (!resp.ok) { let msg = "Trim failed"; try { msg = (await resp.json()).error || msg; } catch {} throw new Error(msg); }
      const blob = await resp.blob();
      const trimmedFile = new File([blob], baseName(lastFileObj.name) + "-trim.wav", { type: "audio/wav" });
      setProgress(false); setBusy(false);
      await transcribeSingleFile(trimmedFile);
    } catch (err) { setProgress(false); setBusy(false); toast("Trim error: " + err.message, 4000); }
  });
  $("btnCompare").addEventListener("click", () => openCompareModal(false));
  $("btnSaveSnapA").addEventListener("click", () => openCompareModal(true));
  $("btnCloseCompare").addEventListener("click", () => $("compareModal").classList.remove("open"));
  $("btnBatchPrev").addEventListener("click", () => {
    const idx = batchItems.findIndex(x => x.id === openedBatchId);
    if (idx > 0) window._openBatchItem(batchItems[idx - 1].id);
  });
  $("btnBatchNext").addEventListener("click", () => {
    const idx = batchItems.findIndex(x => x.id === openedBatchId);
    if (idx >= 0 && idx < batchItems.length - 1) window._openBatchItem(batchItems[idx + 1].id);
  });
  $("btnBatchRerunAll").addEventListener("click", () => {
    if (batchRunning || !ready) return;
    let count = 0;
    for (const it of batchItems) { if (it.file && (it.status === "done" || it.status === "error")) { it.status = "queued"; it.progress = 0; it.error = null; count++; } }
    if (!count) { toast("No re-runnable files with source audio"); return; }
    renderBatchList(); runBatchQueue(null);
  });
  $("batchSearchInput").addEventListener("input", e => { batchSearchQuery = e.target.value; renderBatchList(); });
  document.querySelectorAll("#batchFilterGroup .seg-btn").forEach(btn => {
    btn.addEventListener("click", () => {
      document.querySelectorAll("#batchFilterGroup .seg-btn").forEach(b => b.classList.remove("active"));
      btn.classList.add("active"); batchFilter = btn.dataset.bfilter; renderBatchList();
    });
  });
  $("btnRestoreBatch").addEventListener("click", () => {
    try {
      const data = JSON.parse(localStorage.getItem(BATCH_SESSION_KEY) || "{}");
      for (const s of (data.items || [])) {
        batchItems.push({ id: "b" + (++batchJobSeq), file: null, label: s.label || s.name, langOverride: s.langOverride || "global", status: "done", progress: 1, lang: s.lang, rtf: s.rtf, durationSec: s.durationSec || 0, words: s.words || [], text: s.text || "", error: null });
      }
      $("batchRestoreBanner").hidden = true; renderBatchList(); switchView("batch"); toast("Batch session restored!");
    } catch { toast("Could not restore batch session"); }
  });
  $("btnDismissBatchRestore").addEventListener("click", () => { localStorage.removeItem(BATCH_SESSION_KEY); $("batchRestoreBanner").hidden = true; });
  $("setBurnColor").addEventListener("input", e => { settings.burnColor = e.target.value; saveSettings(); });
  $("setBurnBox").addEventListener("change", e => { settings.burnBox = e.target.value; saveSettings(); });
  $("setBurnPos").addEventListener("change", e => { settings.burnPos = e.target.value; saveSettings(); });
  $("setBurnFont").addEventListener("change", e => { settings.burnFont = e.target.value; saveSettings(); });
  $("btnDictAdd").addEventListener("click", () => {
    const f = $("dictFromInput").value.trim(), t = $("dictToInput").value;
    if (!f) { toast("Enter a word/phrase to replace"); return; }
    const l = loadDictionary(); l.push({ from: f, to: t }); saveDictionary(l);
    $("dictFromInput").value = ""; $("dictToInput").value = ""; renderDictionaryRules(); toast("Dictionary rule added!");
  });
  $("btnDictApply").addEventListener("click", () => {
    const cur = fullPlainText(); const fixed = applyDictionaryRules(cur);
    if (fixed !== cur) { pushUndoSnapshot(cur); editedText = fixed; transcriptView = "edit"; syncViewBtns(); renderTranscript(); toast("Dictionary applied!"); }
    else toast("No matches found");
  });

  // 🧠 SMART Features Bindings (Isolated module web/smart.js)
  if (window.TinySmart) {
    [["smAutoDetect","autoDetect"],["smVoiceCmd","voiceCmd"],["smAutoSummary","autoSummary"],
     ["smSilenceCut","silenceCut"],["smAutoName","autoName"],["smNumFormat","numFormat"],
     ["smBilingualSrt","bilingualSrt"],["smOllama","ollama"],["smWifiSync","wifiSync"],
     ["smChapters","chapters"],["smDialogue","dialogue"],["smHashtags","hashtags"],
     ["smTts","tts"],["smPii","pii"],["smProfanity","profanity"],
     ["smHeatmap","heatmap"],["smBackup","backup"],["smQuoteCard","quoteCard"],
     ["smGlobalSearch","globalSearch"]].forEach(([id, key]) => {
      $(id).addEventListener("change", e => {
        TinySmart.setFlag(key, e.target.checked);
        applySmartVisibility();
        toast(`SMART: ${key} ${e.target.checked ? "ON" : "OFF"}`);
      });
    });
    $("btnRunBench").addEventListener("click", () => {
      const r = TinySmart.runBenchmark();
      settings.threads = r.threads; settings.beam = r.beam; settings.lowCpu = r.lowCpu;
      saveSettings(); syncSettingsUI();
      $("smartBenchNote").textContent = `${r.tier} (${r.ms}ms · ${r.cores}C) → Applied ${r.threads}T · B${r.beam}`;
      toast(`Benchmark: ${r.tier} → ${r.threads}T · B${r.beam}`);
    });
    $("btnSmartFormat").addEventListener("click", () => {
      const cur = fullPlainText(); pushUndoSnapshot(cur);
      editedText = TinySmart.formatNumbersUrls(cur); transcriptView = "edit"; syncViewBtns(); renderTranscript();
      toast("Numbers, times & URLs formatted!");
    });
    $("btnVoiceCmdApply").addEventListener("click", () => {
      const cur = fullPlainText(); pushUndoSnapshot(cur);
      editedText = TinySmart.applyVoiceCommands(cur); transcriptView = "edit"; syncViewBtns(); renderTranscript();
      toast("Voice commands applied!");
    });
    $("btnSilenceCut").addEventListener("click", async () => {
      if (!lastFileObj || !serverInfo?.ffmpeg) { toast("Upload an audio/video file first (FFmpeg required)"); return; }
      setBusy(true); setProgress(true, "Cutting silences via local FFmpeg…", 0.4);
      try {
        const blob = await TinySmart.silenceCut(lastFileObj);
        downloadBlob(blob, baseName(lastFileObj.name) + "-nosilence.wav");
        toast("Jump-cut audio downloaded!");
      } catch (err) { toast("Silence cut error: " + err.message, 4000); }
      finally { setProgress(false); setBusy(false); }
    });
    let lastSummaryText = "";
    $("btnSmartSummary").addEventListener("click", () => {
      const s = TinySmart.extractSummary(fullPlainText());
      lastSummaryText = s.raw;
      $("summaryBody").textContent = s.raw;
      $("summaryModal").classList.add("open");
    });
    $("btnCloseSummary").addEventListener("click", () => $("summaryModal").classList.remove("open"));
    $("btnCopySummary").addEventListener("click", async () => {
      try { await navigator.clipboard.writeText(lastSummaryText); toast("Summary copied!"); } catch {}
    });
    $("btnCheckOllama").addEventListener("click", async () => {
      const d = await TinySmart.checkOllama();
      const sel = $("smOllamaModel");
      if (!d.running) { sel.innerHTML = `<option value="">Ollama not running</option>`; toast("Ollama not running on 127.0.0.1:11434 (optional)"); return; }
      sel.innerHTML = d.models.map(m => `<option value="${esc(m)}" ${m === TinySmart.cfg.ollamaModel ? "selected" : ""}>${esc(m)}</option>`).join("");
      if (d.models.length && !TinySmart.cfg.ollamaModel) TinySmart.setFlag("ollamaModel", d.models[0]);
      toast(`Found ${d.models.length} local Ollama model(s)!`);
    });
    $("smOllamaModel").addEventListener("change", e => TinySmart.setFlag("ollamaModel", e.target.value));
    $("btnOllamaProof").addEventListener("click", async () => {
      const cur = fullPlainText();
      if (!cur.trim()) { toast("No transcript to proofread"); return; }
      let model = TinySmart.cfg.ollamaModel;
      if (!model) {
        const d = await TinySmart.checkOllama();
        if (!d.running || !d.models.length) { toast("Ollama not running locally (optional PC AI)", 3500); return; }
        model = d.models[0]; TinySmart.setFlag("ollamaModel", model);
      }
      setBusy(true); setProgress(true, `AI Proofreading via local Ollama (${model})…`, 0.5);
      try {
        const fixed = await TinySmart.proofreadOllama(cur, model);
        if (fixed) { pushUndoSnapshot(cur); editedText = fixed; transcriptView = "edit"; syncViewBtns(); renderTranscript(); toast("AI Proofread complete!"); }
      } catch (err) { toast(err.message, 4000); }
      finally { setProgress(false); setBusy(false); }
    });
    let lastLanUrl = "";
    async function refreshWifiSyncModal() {
      const info = await TinySmart.getLanInfo();
      lastLanUrl = info.lanUrl;
      $("wifiSyncUrl").innerHTML = info.lanEnabled
        ? `PC LAN URL: <strong><code>${esc(info.lanUrl)}</code></strong><br/><small>Enter this URL in Android TinyASR Settings → Send to PC (same Wi-Fi).</small>`
        : `Server is currently <code>localhost-only</code> (secure).<br/>To accept phone sync on Wi-Fi, run: <code>tools\\python\\python.exe server.py --lan</code><br/><small>Your Wi-Fi IP would be: <code>${esc(info.lanUrl)}</code></small>`;
      const inbox = await TinySmart.getSyncInbox();
      const box = $("wifiInboxList");
      window._syncCache = inbox.items || [];
      if (!window._syncCache.length) { box.innerHTML = `<div style="font-size:12px;color:var(--text-3);">No transcripts received from phone yet.</div>`; return; }
      box.innerHTML = window._syncCache.map((it, idx) => `<div class="compare-col"><div class="compare-head">${esc(it.title)} · ${esc(it.time)} ${it.lang ? `(${esc(it.lang)})` : ""}</div><div class="compare-body" style="max-height:110px;">${esc(it.text)}</div><button class="btn btn-sm" onclick="window._loadSyncItem(${idx})">Open in Studio</button></div>`).join("");
    }
    window._loadSyncItem = idx => {
      const it = (window._syncCache || [])[idx]; if (!it) return;
      clearTranscript(false); editedText = it.text; transcriptView = "edit"; syncViewBtns(); renderTranscript();
      $("wifiSyncModal").classList.remove("open"); toast("Loaded from phone!");
    };
    $("btnWifiSync").addEventListener("click", () => { $("wifiSyncModal").classList.add("open"); refreshWifiSyncModal(); });
    $("btnCloseWifiSync").addEventListener("click", () => $("wifiSyncModal").classList.remove("open"));
    $("btnRefreshInbox").addEventListener("click", refreshWifiSyncModal);
    $("btnCopyLanUrl").addEventListener("click", async () => { if (lastLanUrl) { try { await navigator.clipboard.writeText(lastLanUrl); toast("LAN URL copied!"); } catch {} } });
    $("btnClearInbox").addEventListener("click", async () => { await TinySmart.clearSyncInbox(); refreshWifiSyncModal(); toast("Inbox cleared"); });

    // #11–#20 Smart Feature Handlers
    let lastChaptersText = "";
    $("btnChapters").addEventListener("click", () => {
      const showCh = TinySmart.cfg.chapters !== false, showTags = TinySmart.cfg.hashtags !== false;
      const parts = [];
      if (showCh) {
        parts.push(`YouTube Chapters:\n${TinySmart.generateChapters(paras.flat(), fmtSrtTime)}`);
      }
      if (showTags) {
        parts.push(`Hashtags / Tags:\n${TinySmart.generateHashtags(fullPlainText())}`);
      }
      const h2 = $("chaptersModal").querySelector("h2");
      if (h2) h2.textContent = (showCh && showTags) ? "📑 YouTube Chapters & Hashtags" : showCh ? "📑 YouTube Chapters" : "# Hashtags & Tags";
      lastChaptersText = parts.join("\n\n");
      $("chaptersBody").textContent = lastChaptersText;
      $("chaptersModal").classList.add("open");
    });
    $("btnCloseChapters").addEventListener("click", () => $("chaptersModal").classList.remove("open"));
    $("btnCopyChapters").addEventListener("click", async () => { try { await navigator.clipboard.writeText(lastChaptersText); toast("Chapters & Hashtags copied!"); } catch {} });

    $("btnSpeakerTurns").addEventListener("click", () => {
      const ws = paras.flat();
      if (!ws.length) { toast("No timestamped words yet"); return; }
      const cur = fullPlainText(); pushUndoSnapshot(cur);
      editedText = TinySmart.formatSpeakerTurns(ws); transcriptView = "edit"; syncViewBtns(); renderTranscript();
      toast("Formatted as Speaker A / B!");
    });
    $("btnReadAloud").addEventListener("click", () => {
      if (TinySmart.speaking) { TinySmart.stopSpeak(); $("btnReadAloud").textContent = "🔊 Read"; return; }
      const txt = fullPlainText();
      if (!txt.trim()) { toast("Nothing to read"); return; }
      const ok = TinySmart.speakText(txt, /[\u0900-\u097F]/.test(txt) ? "hi-IN" : "en-IN", () => { $("btnReadAloud").textContent = "🔊 Read"; });
      if (ok) $("btnReadAloud").textContent = "■ Stop";
      else toast("Browser TTS unavailable");
    });
    $("btnRedactPii").addEventListener("click", () => {
      const cur = fullPlainText(); pushUndoSnapshot(cur);
      editedText = TinySmart.redactPII(cur); transcriptView = "edit"; syncViewBtns(); renderTranscript();
      toast("Sensitive phones/emails/OTPs redacted!");
    });
    $("btnMaskAbuse").addEventListener("click", () => {
      const cur = fullPlainText(); pushUndoSnapshot(cur);
      editedText = TinySmart.maskProfanity(cur, TinySmart.cfg.bannedWords || "", "***");
      transcriptView = "edit"; syncViewBtns(); renderTranscript();
      toast("YouTube-safe masking applied!");
    });
    $("smBannedWords").addEventListener("input", e => TinySmart.setFlag("bannedWords", e.target.value));

    let lastQuoteUrl = "";
    $("btnQuoteCard").addEventListener("click", () => {
      const sel = window.getSelection()?.toString()?.trim();
      const txt = sel || fullPlainText().slice(0, 260);
      if (!txt) { toast("No transcript text for poster"); return; }
      lastQuoteUrl = TinySmart.renderQuoteCardDataUrl(txt);
      $("quoteCardPreview").src = lastQuoteUrl;
      $("quoteCardModal").classList.add("open");
    });
    $("btnCloseQuoteCard").addEventListener("click", () => $("quoteCardModal").classList.remove("open"));
    $("btnDownloadQuoteCard").addEventListener("click", () => {
      if (!lastQuoteUrl) return;
      const a = document.createElement("a"); a.href = lastQuoteUrl; a.download = timestampName("png"); a.click();
      toast("Quote poster .PNG downloaded!");
    });

    function runGlobalSearch(q) {
      const box = $("globalSearchResults");
      const term = (q || "").trim().toLowerCase();
      const hits = [];
      for (const it of batchItems) {
        if (!it.text) continue;
        if (!term || it.text.toLowerCase().includes(term) || (it.label || it.file?.name || "").toLowerCase().includes(term)) {
          hits.push({ src: "Batch", title: it.label || it.file?.name || "Batch", text: it.text, batchId: it.id });
        }
      }
      loadHistory().forEach((h, i) => {
        const t = typeof h === "string" ? h : (h.text || "");
        if (!term || t.toLowerCase().includes(term)) hits.push({ src: "History", title: `Saved #${i + 1}`, text: t, histIdx: i });
      });
      if (!hits.length) { box.innerHTML = `<div style="font-size:12px;color:var(--text-3);">No matching transcripts found.</div>`; return; }
      box.innerHTML = hits.slice(0, 30).map(h => `<div class="compare-col"><div class="compare-head">[${h.src}] ${esc(h.title)}</div><div class="compare-body" style="max-height:80px;">${esc(h.text.slice(0, 220))}</div><button class="btn btn-sm" onclick="${h.batchId ? `window._openBatchItem('${h.batchId}');document.getElementById('globalSearchModal').classList.remove('open');` : `window._loadHistory(${h.histIdx});document.getElementById('globalSearchModal').classList.remove('open');`}">Open</button></div>`).join("");
    }
    $("btnGlobalSearch").addEventListener("click", () => { $("globalSearchModal").classList.add("open"); runGlobalSearch($("globalSearchInput").value); });
    $("btnCloseGlobalSearch").addEventListener("click", () => $("globalSearchModal").classList.remove("open"));
    $("globalSearchInput").addEventListener("input", e => runGlobalSearch(e.target.value));

    // #18 Auto-Backup & Restore ALL Settings (.JSON)
    $("btnBackupSettings").addEventListener("click", () => {
      const bundle = {
        app: "TinyASR Studio",
        ts: new Date().toISOString(),
        settings,
        smart: TinySmart.cfg,
        dictionary: loadDictionary(),
        profiles: loadProfiles(),
        bookmarks,
      };
      downloadBlob(new Blob([JSON.stringify(bundle, null, 2)], { type: "application/json" }), "tinyasr-settings-backup.json");
      toast("Full settings backup downloaded!");
    });
    $("restoreSettingsInput").addEventListener("change", async e => {
      const f = e.target.files?.[0]; e.target.value = ""; if (!f) return;
      try {
        const b = JSON.parse(await f.text());
        if (b.settings) { settings = { ...DEFAULT_SETTINGS, ...b.settings }; saveSettings(); }
        if (b.smart) Object.entries(b.smart).forEach(([k, v]) => TinySmart.setFlag(k, v));
        if (Array.isArray(b.dictionary)) saveDictionary(b.dictionary);
        if (Array.isArray(b.profiles)) saveProfiles(b.profiles);
        if (Array.isArray(b.bookmarks)) { bookmarks = b.bookmarks; renderBookmarksStrip(); }
        syncSettingsUI(); applyAppearance(); renderDictionaryRules(); renderContextProfiles();
        sendContextToWorker(); drawWaveMeshFrame(waveTime);
        if (settings.orbs) startWaveMesh(); else stopWaveMesh();
        toast("All settings restored!");
      } catch (err) { toast("Restore failed: " + err.message); }
    });
  }
  $("btnRmFillers").addEventListener("click", removeFillers);
  $("btnFixPunct").addEventListener("click", fixPunctuationSpacing);
  $("btnSwapDanda").addEventListener("click", swapDandaPeriod);
  $("btnUndo").addEventListener("click", () => { if (!editUndo.length) return; editRedo.push(editedText || ""); editedText = editUndo.pop(); renderTranscript(); });
  $("btnRedo").addEventListener("click", () => { if (!editRedo.length) return; editUndo.push(editedText || ""); editedText = editRedo.pop(); renderTranscript(); });

  // Search + Prev/Next + Find & Replace
  $("searchInput").addEventListener("input", e => { searchQuery = e.target.value; searchMatchIdx = 0; renderTranscript(); });
  $("btnSearchPrev").addEventListener("click", () => { if (!currentMatchElements.length) return; searchMatchIdx = (searchMatchIdx - 1 + currentMatchElements.length) % currentMatchElements.length; highlightActiveMatch(true); });
  $("btnSearchNext").addEventListener("click", () => { if (!currentMatchElements.length) return; searchMatchIdx = (searchMatchIdx + 1) % currentMatchElements.length; highlightActiveMatch(true); });
  $("btnToggleReplace").addEventListener("click", () => { $("replaceBar").hidden = !$("replaceBar").hidden; $("cleanupBar").hidden = true; });
  $("btnCloseReplace").addEventListener("click", () => $("replaceBar").hidden = true);
  $("btnReplaceOne").addEventListener("click", () => {
    const q = searchQuery.trim(); if (!q) return;
    const rx = new RegExp(q.replace(/[.*+?^${}()|[\]\\]/g, "\\$&"), "i");
    const t = fullPlainText();
    if (!rx.test(t)) { toast("No match found"); return; }
    applyEditText(t.replace(rx, $("replaceInput").value), "Replaced next match");
  });
  $("btnReplaceAll").addEventListener("click", () => {
    const q = searchQuery.trim(); if (!q) return;
    const rx = new RegExp(q.replace(/[.*+?^${}()|[\]\\]/g, "\\$&"), "gi");
    const t = fullPlainText();
    const count = (t.match(rx) || []).length;
    if (!count) { toast("No matches found"); return; }
    applyEditText(t.replace(rx, $("replaceInput").value), `Replaced ${count} match(es)!`);
  });

  $("btnFontInc").addEventListener("click", () => { settings.fontSize = Math.min(28, settings.fontSize + 1); saveSettings(); syncSettingsUI(); });
  $("btnFontDec").addEventListener("click", () => { settings.fontSize = Math.max(14, settings.fontSize - 1); saveSettings(); syncSettingsUI(); });
  $("transcriptBox").addEventListener("scroll", () => { const el = $("transcriptBox"); followScroll = el.scrollTop + el.clientHeight >= el.scrollHeight - 40; });
  $("transcriptBox").addEventListener("click", ev => {
    const target = ev.target.closest(".w.click, .seg-time[data-t]");
    if (!target) return;
    const t = parseFloat(target.dataset.t), pi = parseInt(target.dataset.p, 10);
    if (!isNaN(t) && !isNaN(pi) && paraSrc[pi]) window._playSeg(t, pi);
  });

  // Copy & Exports
  $("btnCopy").addEventListener("click", async () => {
    const mode = $("copyMode").value;
    const text = mode === "timed" ? buildTimedText() : mode === "md" ? buildMarkdown() : fullPlainText(romanizeMode);
    if (!text) return;
    await navigator.clipboard.writeText(text);
    toast(`Copied (${mode}) to clipboard!`);
  });
  $("btnSaveHistory").addEventListener("click", () => {
    const text = fullPlainText(); if (!text) return;
    const items = loadHistory();
    items.unshift({ date: new Date().toLocaleString(), lang: lastLangUsed || settings.langMode, wordsCount: text.split(/\s+/).filter(Boolean).length, text });
    saveHistory(items); renderHistory(); toast("Saved to History!");
  });
  $("btnBurnVideo").addEventListener("click", burnSubtitlesToMp4);
  $("btnExpTxt").addEventListener("click", () => downloadBlob(new Blob([fullPlainText(romanizeMode)], { type: "text/plain;charset=utf-8" }), timestampName("txt")));
  $("btnExpSrt").addEventListener("click", () => {
    const srt = (window.TinySmart && TinySmart.cfg.bilingualSrt)
      ? TinySmart.buildBilingualSrt(paras.flat(), devanagariToRoman, buildSegments, fmtSrtTime)
      : wordsToSrt(paras.flat());
    downloadBlob(new Blob([srt], { type: "text/plain;charset=utf-8" }), timestampName("srt"));
  });
  $("btnExpDualSrt").addEventListener("click", () => {
    if (!window.TinySmart) return;
    const srt = TinySmart.buildBilingualSrt(paras.flat(), devanagariToRoman, buildSegments, fmtSrtTime);
    downloadBlob(new Blob([srt], { type: "text/plain;charset=utf-8" }), timestampName("bilingual.srt"));
    toast("Dual-line bilingual .SRT downloaded!");
  });
  $("btnExpVtt").addEventListener("click", () => downloadBlob(new Blob([wordsToVtt(paras.flat())], { type: "text/vtt;charset=utf-8" }), timestampName("vtt")));
  $("btnExpLrc").addEventListener("click", () => downloadBlob(new Blob([wordsToLrc(paras.flat())], { type: "text/plain;charset=utf-8" }), timestampName("lrc")));
  $("btnExpMd").addEventListener("click", () => downloadBlob(new Blob([buildMarkdown()], { type: "text/markdown;charset=utf-8" }), timestampName("md")));
  $("btnExpJson").addEventListener("click", () => {
    const payload = { engine: "TinyASR", lang: lastLangUsed || settings.langMode, speedRTF: lastSpeedRtf, durationSec: lastDurationSec, text: fullPlainText(romanizeMode), paragraphs: paras, createdAt: new Date().toISOString() };
    downloadBlob(new Blob([JSON.stringify(payload, null, 2)], { type: "application/json;charset=utf-8" }), timestampName("json"));
  });

  // Batch Controls
  $("batchFileInput").addEventListener("change", () => { if ($("batchFileInput").files.length) addBatchFiles([...$("batchFileInput").files]); $("batchFileInput").value = ""; });
  $("batchFolderInput").addEventListener("change", () => {
    const mediaRe = /\.(mp3|wav|m4a|ogg|opus|flac|aac|wma|amr|webm|mp4|mkv|mov|avi|3gp)$/i;
    const files = [...$("batchFolderInput").files].filter(f => f.type.startsWith("audio/") || f.type.startsWith("video/") || mediaRe.test(f.name));
    $("batchFolderInput").value = "";
    if (!files.length) { toast("No audio/video files found in folder"); return; }
    addBatchFiles(files);
    toast(`Added ${files.length} audio/video file(s) from folder!`);
  });
  $("btnBatchStart").addEventListener("click", () => runBatchQueue(null));
  $("btnBackToBatch")?.addEventListener("click", () => switchView("batch"));
  $("btnDismissBatchReturn")?.addEventListener("click", () => { openedBatchId = null; updateBatchReturnBanner(); });
  $("btnBatchMerge").addEventListener("click", mergeBatchAll);
  $("btnBatchZip").addEventListener("click", exportBatchZip);
  $("btnBatchClear").addEventListener("click", () => { batchItems = []; expandedBatchIds.clear(); openedBatchId = null; localStorage.removeItem(BATCH_SESSION_KEY); updateBatchReturnBanner(); renderBatchList(); });
  $("btnBatchExportAll").addEventListener("click", () => {
    const out = batchItems.filter(it => it.status === "done").map(it => ({ file: it.file.name, lang: it.lang, durationSec: it.durationSec, speedRTF: it.rtf ? 1 / it.rtf : null, text: it.text, words: it.words }));
    downloadBlob(new Blob([JSON.stringify(out, null, 2)], { type: "application/json;charset=utf-8" }), timestampName("batch.json"));
  });

  // Drawers, Modals, Teleprompter, Stats
  $("enginePill").addEventListener("click", () => { updateDiagnosticsUI(); renderPacksStatus(); openDrawer("settingsDrawer", "settingsBackdrop"); });
  $("btnSettings").addEventListener("click", () => { updateDiagnosticsUI(); renderPacksStatus(); openDrawer("settingsDrawer", "settingsBackdrop"); });
  $("btnCloseSettings").addEventListener("click", closeDrawers);
  $("settingsBackdrop").addEventListener("click", closeDrawers);
  $("btnHistory").addEventListener("click", () => { renderHistory(); openDrawer("historyDrawer", "historyBackdrop"); });
  $("btnCloseHistory").addEventListener("click", closeDrawers);
  $("historyBackdrop").addEventListener("click", closeDrawers);
  $("btnClearHistory").addEventListener("click", () => { saveHistory([]); renderHistory(); toast("History cleared"); });
  $("btnStats").addEventListener("click", openStatsModal);
  $("metricsCardClick").addEventListener("click", openStatsModal);
  $("btnCloseStats").addEventListener("click", () => $("statsModal").classList.remove("open"));
  $("statsModal").addEventListener("click", e => { if (e.target === $("statsModal")) $("statsModal").classList.remove("open"); });
  $("btnShortcuts").addEventListener("click", () => $("shortcutsModal").classList.add("open"));
  $("btnCloseShortcuts").addEventListener("click", () => $("shortcutsModal").classList.remove("open"));
  $("shortcutsModal").addEventListener("click", e => { if (e.target === $("shortcutsModal")) $("shortcutsModal").classList.remove("open"); });

  $("btnTeleprompter").addEventListener("click", () => { $("teleprompterOverlay").hidden = false; updateTeleprompter(); });
  $("btnCloseTp").addEventListener("click", () => $("teleprompterOverlay").hidden = true);
  $("tpFontSize").addEventListener("input", e => $("tpText").style.fontSize = e.target.value + "px");
  $("tpToggleObs").addEventListener("click", () => { $("teleprompterOverlay").classList.toggle("obs-mode"); $("tpToggleObs").classList.toggle("active-toggle"); });

  // Settings Inputs
  $("btnRetryMt").addEventListener("click", () => {
    settings.threads = Math.max(1, Math.min(navigator.hardwareConcurrency || 4, Math.max(2, Math.floor((navigator.hardwareConcurrency || 4) / 2))));
    saveSettings(); syncSettingsUI(); bootEngine(); toast("Retrying multi-threaded WASM engine…");
  });
  $("setBeam").addEventListener("change", e => { settings.beam = Number(e.target.value); saveSettings(); updateBeamQuickPill(); });
  $("setThreads").addEventListener("input", e => { settings.threads = Number(e.target.value); $("valThreads").textContent = String(settings.threads); saveSettings(); });
  $("setLowCpu").addEventListener("change", e => { settings.lowCpu = e.target.checked; saveSettings(); });
  $("setRelaxed").addEventListener("change", e => { settings.relaxed = e.target.checked; saveSettings(); });
  $("setTinypar").addEventListener("change", e => { settings.tinypar = e.target.checked; saveSettings(); if (worker) worker.postMessage({ type: "setPara", enabled: settings.tinypar }); renderPacksStatus(); });
  $("setFfmpeg").addEventListener("change", e => { settings.ffmpeg = e.target.checked; saveSettings(); });
  $("setCleanAudio").addEventListener("change", e => {
    settings.cleanAudio = e.target.checked; saveSettings();
    toast(e.target.checked ? "Audio Boost / Denoise ON (highpass + afftdn + loudnorm)" : "Audio Boost / Denoise OFF");
    updateTelemetry();
  });
  $("setShowTelemetry").addEventListener("change", e => {
    settings.showTelemetry = e.target.checked; saveSettings();
    $("telemetryStrip").hidden = !e.target.checked;
    if (e.target.checked) updateTelemetry();
  });
  $("setPreload").addEventListener("change", e => { settings.preload = e.target.checked; saveSettings(); });

  $("setSrtChars").addEventListener("input", e => { settings.srtChars = Number(e.target.value); $("valSrtChars").textContent = String(settings.srtChars); saveSettings(); });
  $("setSrtDur").addEventListener("input", e => { settings.srtDur = Number(e.target.value); $("valSrtDur").textContent = settings.srtDur.toFixed(1) + "s"; saveSettings(); });
  $("setBurnSize").addEventListener("input", e => { settings.burnSize = Number(e.target.value); $("valBurnSize").textContent = String(settings.burnSize); saveSettings(); });
  $("setBurnMargin").addEventListener("input", e => { settings.burnMargin = Number(e.target.value); $("valBurnMargin").textContent = settings.burnMargin + "px"; saveSettings(); });

  // Saved Context Profiles
  $("btnSaveProfile").addEventListener("click", () => {
    const name = $("ctxProfileName").value.trim(); if (!name) { toast("Enter a profile name"); return; }
    const list = loadProfiles();
    list.push({ name, title: $("ctxTitle").value, desc: $("ctxDesc").value, caption: $("ctxCaption").value, score: Number($("ctxScore").value) });
    saveProfiles(list); $("ctxProfileName").value = ""; renderContextProfiles(); toast(`Saved profile "${name}"`);
  });
  $("ctxProfileSelect").addEventListener("change", e => {
    const idx = e.target.value; if (idx === "") return;
    const p = loadProfiles()[+idx]; if (!p) return;
    $("ctxTitle").value = p.title || ""; $("ctxDesc").value = p.desc || ""; $("ctxCaption").value = p.caption || ""; $("ctxScore").value = String(p.score ?? 1.5); $("valCtxScore").textContent = Number(p.score ?? 1.5).toFixed(1);
    settings.ctxTitle = p.title || ""; settings.ctxDesc = p.desc || ""; settings.ctxCaption = p.caption || ""; settings.ctxScore = Number(p.score ?? 1.5);
    saveSettings(); sendContextToWorker(); toast(`Applied "${p.name}"`);
  });
  $("btnDelProfile").addEventListener("click", () => {
    const idx = $("ctxProfileSelect").value; if (idx === "") return;
    const list = loadProfiles(); list.splice(+idx, 1); saveProfiles(list); renderContextProfiles(); toast("Profile deleted");
  });
  $("ctxScore").addEventListener("input", e => { settings.ctxScore = Number(e.target.value); $("valCtxScore").textContent = settings.ctxScore.toFixed(1); saveSettings(); });
  $("btnApplyCtx").addEventListener("click", () => { settings.ctxTitle = $("ctxTitle").value; settings.ctxDesc = $("ctxDesc").value; settings.ctxCaption = $("ctxCaption").value; saveSettings(); sendContextToWorker(); toast("Context biasing applied!"); });
  $("btnClearCtx").addEventListener("click", () => { settings.ctxTitle = ""; settings.ctxDesc = ""; settings.ctxCaption = ""; $("ctxTitle").value = ""; $("ctxDesc").value = ""; $("ctxCaption").value = ""; saveSettings(); sendContextToWorker(); toast("Context biasing cleared"); });

  // Mic & Auto-LID
  $("setMicDevice").addEventListener("change", e => { settings.micDevice = e.target.value; saveSettings(); });
  $("btnRefreshMics").addEventListener("click", refreshMicDevices);
  $("setSilencePause").addEventListener("change", e => { settings.silencePause = e.target.checked; saveSettings(); });
  $("setAutoDraft").addEventListener("change", e => { settings.autoDraft = e.target.checked; saveSettings(); });
  $("setRawMic").addEventListener("change", e => { settings.rawMic = e.target.checked; saveSettings(); });
  $("setEcho").addEventListener("change", e => { settings.echo = e.target.checked; saveSettings(); });
  $("setNoise").addEventListener("change", e => { settings.noise = e.target.checked; saveSettings(); });
  $("setAgc").addEventListener("change", e => { settings.agc = e.target.checked; saveSettings(); });
  $("setAutoHiScript").addEventListener("change", e => { settings.autoHiScript = e.target.value; saveSettings(); });
  $("setLidMinP").addEventListener("input", e => { settings.lidMinP = Number(e.target.value); $("valLidMinP").textContent = settings.lidMinP + "%"; saveSettings(); });
  $("setVadFloor").addEventListener("input", e => { settings.vadFloor = Number(e.target.value); $("valVadFloor").textContent = settings.vadFloor + " dB"; saveSettings(); });
  $("setAutoScroll").addEventListener("change", e => { settings.autoScroll = e.target.checked; saveSettings(); });

  // Appearance
  $("btnThemeMode").addEventListener("click", () => {
    settings.themeMode = settings.themeMode === "dark" ? "light" : "dark";
    saveSettings(); applyAppearance(); if (!vizRaf) drawVisualizer(); drawWaveMeshFrame(waveTime);
    toast(settings.themeMode === "dark" ? "Dark Black Liquid Glass" : "Light White Liquid Glass");
  });
  $("modeDark").addEventListener("click", () => { settings.themeMode = "dark"; saveSettings(); applyAppearance(); if (!vizRaf) drawVisualizer(); drawWaveMeshFrame(waveTime); });
  $("modeLight").addEventListener("click", () => { settings.themeMode = "light"; saveSettings(); applyAppearance(); if (!vizRaf) drawVisualizer(); drawWaveMeshFrame(waveTime); });
  document.querySelectorAll("[data-settheme]").forEach(btn => btn.addEventListener("click", () => { settings.themePreset = btn.dataset.settheme; saveSettings(); applyAppearance(); drawWaveMeshFrame(waveTime); }));
  $("setBlur").addEventListener("input", e => { settings.blur = Number(e.target.value); $("valBlur").textContent = settings.blur + "px"; saveSettings(); applyAppearance(); });
  $("setOpacity").addEventListener("input", e => { settings.opacity = Number(e.target.value); $("valOpacity").textContent = settings.opacity + "%"; saveSettings(); applyAppearance(); });
  $("setFontSize").addEventListener("input", e => { settings.fontSize = Number(e.target.value); $("valFontSize").textContent = settings.fontSize + "px"; saveSettings(); applyAppearance(); });
  $("setOrbs").addEventListener("change", e => { settings.orbs = e.target.checked; saveSettings(); applyAppearance(); if (settings.orbs) startWaveMesh(); else stopWaveMesh(); });

  $("btnLoadAllPacks").addEventListener("click", preloadBothPacks);
  $("btnFreeRam").addEventListener("click", () => unloadModelsAndFreeRam(null));
  $("btnReloadEngine").addEventListener("click", () => { closeDrawers(); bootEngine(); toast("Restarting WASM engine…"); });
  $("btnResetSettings").addEventListener("click", () => { settings = { ...DEFAULT_SETTINGS }; saveSettings(); syncSettingsUI(); sendContextToWorker(); drawWaveMeshFrame(waveTime); toast("Settings reset to defaults"); });

  // Full-page Drag & Drop
  let dragDepth = 0;
  document.addEventListener("dragenter", e => { e.preventDefault(); dragDepth++; $("dropOverlay").classList.add("show"); });
  document.addEventListener("dragover", e => e.preventDefault());
  document.addEventListener("dragleave", e => { e.preventDefault(); dragDepth = Math.max(0, dragDepth - 1); if (!dragDepth) $("dropOverlay").classList.remove("show"); });
  document.addEventListener("drop", e => {
    e.preventDefault(); dragDepth = 0; $("dropOverlay").classList.remove("show");
    const files = [...(e.dataTransfer?.files || [])]; if (!files.length) return;
    if (files.length > 1 || $("viewBatch").classList.contains("active")) addBatchFiles(files);
    else transcribeSingleFile(files[0]);
  });

  // Keyboard Shortcuts (including J/K/L, Ctrl+Enter, F)
  document.addEventListener("keydown", e => {
    const inInput = ["INPUT", "TEXTAREA", "SELECT"].includes(document.activeElement?.tagName);
    if (e.key === "Escape") { closeDrawers(); return; }
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "k") { e.preventDefault(); $("searchInput").focus(); return; }
    if ((e.ctrlKey || e.metaKey) && e.key === ",") { e.preventDefault(); updateDiagnosticsUI(); renderPacksStatus(); openDrawer("settingsDrawer", "settingsBackdrop"); return; }
    if ((e.ctrlKey || e.metaKey) && e.key === "Enter" && lastAudioPcm && !busyFlag) { e.preventDefault(); rerunLastAudio(); return; }
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "s") { e.preventDefault(); if (!$("btnExpTxt").disabled) $("btnExpTxt").click(); return; }
    if ((e.ctrlKey || e.metaKey) && e.shiftKey && e.key.toLowerCase() === "c") { e.preventDefault(); if (!$("btnCopy").disabled) $("btnCopy").click(); return; }
    if (!inInput) {
      if (e.key === " " && ready) { e.preventDefault(); toggleRecord(); }
      else if (e.key === "?") { $("shortcutsModal").classList.add("open"); }
      else if (e.key.toLowerCase() === "f") { $("teleprompterOverlay").hidden = !$("teleprompterOverlay").hidden; updateTeleprompter(); }
      else if (e.key.toLowerCase() === "j" && pl.duration) { pl.currentTime = Math.max(0, pl.currentTime - 5); }
      else if (e.key.toLowerCase() === "k" && pl.duration) { if (pl.paused) pl.play(); else pl.pause(); }
      else if (e.key.toLowerCase() === "l" && pl.duration) { pl.currentTime = Math.min(pl.duration, pl.currentTime + 5); }
    }
  });
}

// -------------------- Silk Wireframe Wave Mesh Backdrop --------------------
let waveRaf = null, waveTime = 0;
function hexToRgba(hex, alpha) {
  const h = (hex || "#5efca0").trim().replace("#", "");
  if (h.length !== 6) return `rgba(94, 252, 160, ${alpha})`;
  return `rgba(${parseInt(h.slice(0,2),16)}, ${parseInt(h.slice(2,4),16)}, ${parseInt(h.slice(4,6),16)}, ${alpha})`;
}
function resizeWaveCanvas() {
  const c = $("waveCanvas"); if (!c) return;
  const dpr = Math.min(window.devicePixelRatio || 1, 2);
  c.width = Math.floor(window.innerWidth * dpr);
  c.height = Math.floor(window.innerHeight * dpr);
  c.getContext("2d").setTransform(dpr, 0, 0, dpr, 0, 0);
}
function drawWaveRibbon(ctx, W, H, t, cfg) {
  const { lines, baseY1, baseY2, amp1, amp2, freq1, freq2, phase, twistFreq, twistAmp, colorA, colorB, alpha } = cfg;
  const steps = 110;
  const grad = ctx.createLinearGradient(0, H * 0.75, W, H * 0.15);
  grad.addColorStop(0, hexToRgba(colorB, alpha * 0.85));
  grad.addColorStop(0.5, hexToRgba(colorA, alpha));
  grad.addColorStop(1, hexToRgba(colorB, alpha * 0.72));
  ctx.strokeStyle = grad; ctx.lineWidth = 1.05;
  for (let i = 0; i < lines; i++) {
    const k = i / (lines - 1) - 0.5;
    ctx.beginPath();
    for (let s = 0; s <= steps; s++) {
      const u = s / steps, x = u * (W + 80) - 40;
      const cy = baseY1 + (baseY2 - baseY1) * u + Math.sin(u * freq1 + t * 0.55 + phase) * amp1 + Math.cos(u * freq2 - t * 0.35 + phase * 1.4) * amp2;
      const spread = Math.sin(u * twistFreq + t * 0.28 + phase * 0.8) * twistAmp + Math.cos(u * 2.1 - t * 0.18 + phase) * (twistAmp * 0.45);
      const y = cy + k * spread * 1.85;
      if (s === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
    }
    ctx.stroke();
  }
}
function drawWaveMeshFrame(t) {
  const c = $("waveCanvas"); if (!c) return;
  const ctx = c.getContext("2d"), W = window.innerWidth, H = window.innerHeight;
  ctx.clearRect(0, 0, W, H);
  const cs = getComputedStyle(document.body);
  const c1 = cs.getPropertyValue("--wave-line-1").trim() || "#5efca0";
  const c2 = cs.getPropertyValue("--wave-line-2").trim() || "#22d3ee";
  const c3 = cs.getPropertyValue("--wave-line-3").trim() || "#a3ff6a";
  const isLight = settings.themeMode === "light";
  const em = settings.themePreset === "emerald";
  drawWaveRibbon(ctx, W, H, t, { lines: 20, baseY1: H * 0.50, baseY2: H * 0.16, amp1: H * 0.11, amp2: H * 0.055, freq1: 5.2, freq2: 8.6, phase: 0.4, twistFreq: 4.1, twistAmp: H * 0.125, colorA: isLight && em ? "#059669" : c1, colorB: isLight && em ? "#0284c7" : c3, alpha: isLight ? 0.36 : 0.50 });
  drawWaveRibbon(ctx, W, H, t, { lines: 20, baseY1: H * 0.90, baseY2: H * 0.44, amp1: H * 0.095, amp2: H * 0.05, freq1: 4.4, freq2: 7.4, phase: 2.35, twistFreq: 3.6, twistAmp: H * 0.14, colorA: isLight && em ? "#0284c7" : c2, colorB: isLight && em ? "#10b981" : c1, alpha: isLight ? 0.32 : 0.46 });
}
let lastWaveDraw = 0;
let scrollPauseUntil = 0;
window.addEventListener("scroll", () => {
  scrollPauseUntil = performance.now() + 180;
}, { passive: true });

function waveLoop(ts) {
  if (!settings.orbs || document.hidden) { waveRaf = null; return; }
  // Pause canvas redraws briefly while actively scrolling so backdrop-filter stays buttery smooth!
  if (performance.now() >= scrollPauseUntil && ts - lastWaveDraw >= 40) {
    lastWaveDraw = ts;
    waveTime += 0.025;
    drawWaveMeshFrame(waveTime);
  }
  waveRaf = requestAnimationFrame(waveLoop);
}
function startWaveMesh() { resizeWaveCanvas(); drawWaveMeshFrame(waveTime); if (!waveRaf && settings.orbs && !document.hidden) waveRaf = requestAnimationFrame(waveLoop); }
function stopWaveMesh() { if (waveRaf) { cancelAnimationFrame(waveRaf); waveRaf = null; } drawWaveMeshFrame(waveTime); }
document.addEventListener("visibilitychange", () => {
  if (document.hidden) { if (waveRaf) { cancelAnimationFrame(waveRaf); waveRaf = null; } }
  else if (settings.orbs && !waveRaf) waveRaf = requestAnimationFrame(waveLoop);
});
window.addEventListener("resize", () => { resizeWaveCanvas(); drawWaveMeshFrame(waveTime); });

// -------------------- Live Anti-Cache Auto-Updater (No Manual Refresh Needed!) --------------------
let _liveVer = null;
function startLiveWatcher() {
  async function check() {
    if (document.hidden) return;
    try {
      const r = await fetch("/api/version?t=" + Date.now(), { cache: "no-store" });
      if (!r.ok) return;
      const v = await r.json();
      if (!_liveVer) { _liveVer = v; return; }
      // CSS-only update: hot-swap stylesheet immediately without losing transcripts or batch!
      if (v.css !== _liveVer.css) {
        const link = document.querySelector('link[rel="stylesheet"][href*="styles.css"]');
        if (link) link.href = `styles.css?v=${v.css}`;
        _liveVer.css = v.css;
        toast("Style updated live ✨");
      }
      // JS/HTML/SMART update: auto-reload cleanly when idle (never interrupts recording, transcription or batch!)
      if (v.js !== _liveVer.js || v.html !== _liveVer.html || v.smart !== _liveVer.smart) {
        const busy = (typeof recording !== "undefined" && recording)
          || (typeof batchRunning !== "undefined" && batchRunning)
          || (typeof busyFlag !== "undefined" && busyFlag);
        if (!busy) {
          toast("New update detected — updating…");
          _liveVer = v;
          setTimeout(() => location.reload(), 450);
        }
      }
    } catch {}
  }
  check();
  setInterval(check, 3000);
}

// -------------------- Live Telemetry Strip (RAM, Elapsed, ETA, WPM, Mic CLIP, VAD, Config) --------------------
function startJobTimer() {
  stopJobTimer();
  jobStartPerf = performance.now();
  jobTimerId = setInterval(() => {
    if (!busyFlag || !jobStartPerf) return;
    const el = (performance.now() - jobStartPerf) / 1000;
    const tEl = $("telTime");
    if (tEl && !tEl.textContent.includes("ETA")) tEl.textContent = `Elapsed ${el.toFixed(1)}s…`;
  }, 300);
}
function stopJobTimer() {
  if (jobTimerId) { clearInterval(jobTimerId); jobTimerId = null; }
  jobStartPerf = 0;
}
function updateTelemetry() {
  if (settings.showTelemetry === false || document.hidden) return;
  // 1. RAM (Chrome/Edge JS Heap + Loaded Model Estimate)
  let estMb = 8; // Silero VAD baseline
  if (loaded[PACKS.hi.file]) estMb += 110;
  if (loaded[PACKS.en.file]) estMb += 115;
  if (lidLangs) estMb += 18;
  const heapMb = (performance.memory && performance.memory.usedJSHeapSize)
    ? Math.round(performance.memory.usedJSHeapSize / (1024 * 1024))
    : null;
  $("telRam").textContent = heapMb !== null
    ? `RAM ~${heapMb + estMb} MB (JS ${heapMb} + M ${estMb})`
    : `RAM ~${estMb} MB (models)`;
  // 2. WPM & Words (O(1) zero-allocation read from metricWords!)
  const wCnt = parseInt($("metricWords")?.textContent || "0", 10) || 0;
  const dur = recording ? ((performance.now() - recording.t0) / 1000) : lastDurationSec;
  const wpm = dur > 2 ? Math.round((wCnt / dur) * 60) : 0;
  $("telWpm").textContent = `${wCnt}w · ${wpm || "—"} WPM`;
  // 3. Mic level & CLIP!
  const micEl = $("telMic");
  if (recording) {
    const dbTxt = $("dbMeter")?.textContent || "--";
    const dbNum = parseFloat(dbTxt);
    if (!isNaN(dbNum) && dbNum >= -1.5) { micEl.textContent = `Mic ${dbTxt} CLIP!`; micEl.className = "tel-pill crit"; }
    else if (!isNaN(dbNum) && dbNum < -45) { micEl.textContent = `Mic ${dbTxt} LOW`; micEl.className = "tel-pill warn"; }
    else { micEl.textContent = `Mic ${dbTxt}`; micEl.className = "tel-pill ok"; }
  } else { micEl.textContent = "Mic Idle"; micEl.className = "tel-pill"; }
  // 4. VAD dot
  const dot = $("telVadDot"), vtxt = $("telVadText");
  if (recording) {
    if (autoPausedBySilence) { dot.className = "vad-dot pause"; vtxt.textContent = "Auto-Paused"; }
    else {
      const dbNum = parseFloat($("dbMeter")?.textContent || "-99");
      if (!isNaN(dbNum) && dbNum > (settings.vadFloor || -55)) { dot.className = "vad-dot speak"; vtxt.textContent = "Speaking"; }
      else { dot.className = "vad-dot"; vtxt.textContent = "Silence"; }
    }
  } else if (busyFlag) { dot.className = "vad-dot pause"; vtxt.textContent = "Working"; }
  else { dot.className = "vad-dot"; vtxt.textContent = "Idle"; }
  // 5. Active engine config chip
  $("telConfig").textContent = [
    `${activeThreads}T`,
    relaxedActive ? "SIMD" : "Base",
    `B${settings.beam}`,
    settings.cleanAudio ? "Denoise" : null,
  ].filter(Boolean).join(" · ");
}

// -------------------- Startup --------------------
async function init() {
  syncSettingsUI();
  bindEvents();
  startWaveMesh();
  drawVisualizer();
  renderBatchList();
  refreshMicDevices();
  checkDraftOnBoot();
  checkBatchSessionRestore();
  if (window.TinySmart && TinySmart.cfg.autoDetect) {
    const r = TinySmart.runBenchmark();
    settings.threads = r.threads; settings.beam = r.beam; settings.lowCpu = r.lowCpu;
    saveSettings(); syncSettingsUI();
    $("smartBenchNote").textContent = `${r.tier} (${r.ms}ms · ${r.cores}C) → Auto ${r.threads}T · B${r.beam}`;
  }
  updateTelemetry();
  setInterval(updateTelemetry, 1500);
  startLiveWatcher();
  try {
    const r = await fetch("/api/info", { cache: "no-store" });
    if (r.ok) {
      serverInfo = await r.json();
      $("ffmpegHint").textContent = serverInfo.ffmpeg ? "FFmpeg detected — .opus/.ogg/.mkv/.flac + Burn MP4" : "FFmpeg not installed (browser decoding only)";
      renderPacksStatus();
    }
  } catch {}
  bootEngine();
}
init();
