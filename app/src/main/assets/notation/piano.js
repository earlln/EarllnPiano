// Plays a MIDI file with recorded piano notes (Salamander Grand Piano, see NOTICE.txt)
// through Web Audio, in place of Android's own MIDI synthesizer. The notes come in
// piano-samples.js, which is loaded the first time something is played.
//
// PianoPlayer.start(midiBase64, fromMs, melody, onEnd) plays from [fromMs] into the file;
// position() is where playing is, in ms into the file; pause(), resume() and stop().
// Channel 16 (index 15) of the file is the metronome: it gets a short click, not a note.
(function () {
  var ctx = null, out = null, buffers = null, loading = null;
  var clickHi = null, clickLo = null;
  var events = [], next = 0, endMs = 0;
  var t0 = 0, from = 0, running = false, pausedAt = null, melodyOn = true;
  var timer = null, sounding = [], onEnd = null;
  var LOOK_MS = 900, TICK_MS = 40;

  // ---- reading a MIDI file ----

  function bytes(b64) {
    var bin = atob(b64), b = new Uint8Array(bin.length);
    for (var i = 0; i < bin.length; i++) b[i] = bin.charCodeAt(i);
    return b;
  }

  /** The notes of a standard MIDI file: {ms, end, note, vel, ch}, in time order. */
  function readMidi(b) {
    var p = 0;
    function u32() { var v = (b[p] << 24 >>> 0) + (b[p + 1] << 16) + (b[p + 2] << 8) + b[p + 3]; p += 4; return v; }
    function u16() { var v = (b[p] << 8) | b[p + 1]; p += 2; return v; }
    function vlq() { var v = 0, c; do { c = b[p++]; v = (v << 7) | (c & 0x7f); } while (c & 0x80); return v; }
    if (u32() !== 0x4d546864) throw new Error('not MIDI');
    var hlen = u32(), hstart = p;
    u16(); var ntracks = u16(), division = u16();
    p = hstart + hlen;
    var tempos = [], raw = [];
    for (var t = 0; t < ntracks && p < b.length; t++) {
      if (u32() !== 0x4d54726b) break;
      var len = u32(), end = p + len, tick = 0, status = 0, open = {};
      while (p < end) {
        tick += vlq();
        var s = b[p];
        if (s & 0x80) { status = s; p++; } else s = status;
        var kind = s & 0xf0, ch = s & 0x0f;
        if (s === 0xff) {
          var type = b[p++], ml = vlq();
          if (type === 0x51) tempos.push({ tick: tick, us: (b[p] << 16) | (b[p + 1] << 8) | b[p + 2] });
          p += ml;
        } else if (s === 0xf0 || s === 0xf7) {
          p += vlq();
        } else if (kind === 0x90 || kind === 0x80) {
          var note = b[p++], vel = b[p++], key = ch * 128 + note;
          if (kind === 0x90 && vel > 0) {
            (open[key] = open[key] || []).push(raw.length);
            raw.push({ tick: tick, endTick: tick, note: note, vel: vel, ch: ch });
          } else if (open[key] && open[key].length) {
            raw[open[key].shift()].endTick = tick;
          }
        } else if (kind === 0xc0 || kind === 0xd0) {
          p += 1;
        } else {
          p += 2;
        }
      }
      p = end;
    }
    tempos.sort(function (x, y) { return x.tick - y.tick; });
    // Ticks to ms, through every tempo change.
    var marks = [{ tick: 0, ms: 0, us: 500000 }];
    for (var i = 0; i < tempos.length; i++) {
      var last = marks[marks.length - 1];
      var ms = last.ms + (tempos[i].tick - last.tick) * last.us / division / 1000;
      if (tempos[i].tick === last.tick) { last.us = tempos[i].us; continue; }
      marks.push({ tick: tempos[i].tick, ms: ms, us: tempos[i].us });
    }
    function toMs(tk) {
      var lo = 0, hi = marks.length - 1;
      while (lo < hi) { var mid = (lo + hi + 1) >> 1; if (marks[mid].tick <= tk) lo = mid; else hi = mid - 1; }
      var m = marks[lo];
      return m.ms + (tk - m.tick) * m.us / division / 1000;
    }
    var notes = raw.map(function (r) {
      return { ms: toMs(r.tick), end: toMs(Math.max(r.endTick, r.tick)), note: r.note, vel: r.vel, ch: r.ch };
    });
    notes.sort(function (x, y) { return x.ms - y.ms; });
    return notes;
  }

  // ---- the sound ----

  function setUp() {
    if (ctx) return;
    var AC = window.AudioContext || window.webkitAudioContext;
    ctx = new AC({ latencyHint: 'playback' });
    var comp = ctx.createDynamicsCompressor();
    comp.threshold.value = -14; comp.knee.value = 12; comp.ratio.value = 4;
    comp.attack.value = 0.005; comp.release.value = 0.2;
    out = ctx.createGain();
    out.gain.value = 1.8;
    // A little room around the piano.
    var wet = ctx.createGain(); wet.gain.value = 0.22;
    var verb = ctx.createConvolver(); verb.buffer = room(1.8);
    out.connect(comp);
    out.connect(verb); verb.connect(wet); wet.connect(comp);
    comp.connect(ctx.destination);
    clickHi = click(1760, 0.9);
    clickLo = click(1320, 0.6);
  }

  function room(seconds) {
    var rate = ctx.sampleRate, n = Math.round(rate * seconds), buf = ctx.createBuffer(2, n, rate);
    for (var c = 0; c < 2; c++) {
      var d = buf.getChannelData(c);
      for (var i = 0; i < n; i++) d[i] = (Math.random() * 2 - 1) * Math.pow(1 - i / n, 3);
    }
    return buf;
  }

  function click(freq, level) {
    var rate = ctx.sampleRate, n = Math.round(rate * 0.05), buf = ctx.createBuffer(1, n, rate), d = buf.getChannelData(0);
    for (var i = 0; i < n; i++) d[i] = Math.sin(2 * Math.PI * freq * i / rate) * level * Math.exp(-i / (rate * 0.008));
    return buf;
  }

  function loadScript(src) {
    return new Promise(function (ok, fail) {
      var s = document.createElement('script');
      s.src = src; s.onload = ok; s.onerror = function () { fail(new Error(src)); };
      document.head.appendChild(s);
    });
  }

  function decode(b64) {
    var b = bytes(b64).buffer;
    return new Promise(function (ok, fail) { ctx.decodeAudioData(b, ok, fail); });
  }

  /** The recorded notes, decoded once: [{note, buffer}] from low to high. */
  function load() {
    if (buffers) return Promise.resolve(buffers);
    if (loading) return loading;
    loading = (window.PIANO_SAMPLES ? Promise.resolve() : loadScript('piano-samples.js')).then(function () {
      var keys = Object.keys(window.PIANO_SAMPLES).map(Number).sort(function (a, b) { return a - b; });
      return Promise.all(keys.map(function (k) {
        return decode(window.PIANO_SAMPLES[k]).then(function (buf) { return { note: k, buffer: buf }; });
      }));
    }).then(function (list) {
      buffers = list;
      window.PIANO_SAMPLES = null;
      return list;
    });
    loading.catch(function () { loading = null; });
    return loading;
  }

  function nearest(note) {
    var best = buffers[0];
    for (var i = 1; i < buffers.length; i++) {
      if (Math.abs(buffers[i].note - note) < Math.abs(best.note - note)) best = buffers[i];
    }
    return best;
  }

  function sound(e, when) {
    var src = ctx.createBufferSource(), g = ctx.createGain();
    var dur = Math.max(0.05, (e.end - e.ms) / 1000);
    if (e.ch === 15) {
      src.buffer = e.vel >= 120 ? clickHi : clickLo;
      g.gain.value = 0.9;
      src.connect(g); g.connect(ctx.destination);
      src.start(when);
      return;
    }
    if (!melodyOn) return;
    var s = nearest(e.note);
    src.buffer = s.buffer;
    src.playbackRate.value = Math.pow(2, (e.note - s.note) / 12);
    var level = Math.pow(e.vel / 127, 1.6) * 1.1;
    g.gain.setValueAtTime(level, when);
    // Let go when the note ends: the string is damped over a short moment.
    g.gain.setTargetAtTime(0, when + dur, 0.1);
    src.connect(g); g.connect(out);
    src.start(when);
    src.stop(when + dur + 0.8);
    var item = { src: src, gain: g, stop: when + dur + 0.8 };
    sounding.push(item);
    src.onended = function () { var i = sounding.indexOf(item); if (i >= 0) sounding.splice(i, 1); };
  }

  function silence() {
    var now = ctx ? ctx.currentTime : 0;
    for (var i = 0; i < sounding.length; i++) {
      try {
        sounding[i].gain.gain.cancelScheduledValues(now);
        sounding[i].gain.gain.setTargetAtTime(0, now, 0.03);
        sounding[i].src.stop(now + 0.2);
      } catch (e) { /* already stopped */ }
    }
    sounding = [];
  }

  function position() {
    if (pausedAt !== null) return pausedAt;
    if (!running || !ctx) return -1;
    return Math.max(from, from + (ctx.currentTime - t0) * 1000);
  }

  /** Schedules what sounds in the next moment, and ends when everything has sounded. */
  function tick() {
    if (!running) return;
    var now = position();
    while (next < events.length && events[next].ms < now + LOOK_MS) {
      var e = events[next++];
      if (e.ms < from - 1) continue;
      sound(e, t0 + (e.ms - from) / 1000);
    }
    if (now >= endMs + 400) {
      var done = onEnd;
      api.stop();
      if (done) done();
      return;
    }
    if (window.EP && EP.playAt) EP.playAt(Math.round(now));
  }

  function begin(at) {
    from = at;
    next = 0;
    while (next < events.length && events[next].ms < at - 1) next++;
    t0 = ctx.currentTime + 0.12;
    running = true;
    pausedAt = null;
    clearInterval(timer);
    timer = setInterval(tick, TICK_MS);
    tick();
  }

  /** Starts from where playing stands as soon as the recorded notes are ready. */
  function whenLoaded() {
    var token = {};
    api._token = token;
    if (buffers) { begin(pausedAt); return Promise.resolve(); }
    return load().then(function () {
      if (api._token === token && pausedAt !== null) begin(pausedAt);
    });
  }

  var api = {
    /** Loads the recorded notes ahead of time, so the first play starts at once. */
    prepare: function () { try { setUp(); load(); } catch (e) { /* tried again on play */ } },

    start: function (midi, fromMs, melody, done) {
      api.stop();
      setUp();
      if (ctx.state === 'suspended') ctx.resume();
      events = readMidi(bytes(midi));
      endMs = 0;
      for (var i = 0; i < events.length; i++) if (events[i].end > endMs) endMs = events[i].end;
      melodyOn = melody !== false;
      onEnd = done || null;
      pausedAt = fromMs || 0;   // counts as where playing is until the notes are ready
      return whenLoaded();
    },

    position: position,

    pause: function () {
      api._token = null;          // still loading: do not start when done
      if (!running) return position();
      var at = position();
      running = false;
      clearInterval(timer);
      silence();
      pausedAt = at;
      return at;
    },

    resume: function () {
      if (pausedAt === null || !events.length) return;
      if (ctx.state === 'suspended') ctx.resume();
      whenLoaded();
    },

    stop: function () {
      api._token = null;
      running = false;
      clearInterval(timer);
      if (ctx) silence();
      pausedAt = null;
      events = [];
    }
  };
  window.PianoPlayer = api;
  // Exposed for checking the reading of MIDI files.
  window.PianoPlayer._readMidi = function (b64) { return readMidi(bytes(b64)); };
})();
