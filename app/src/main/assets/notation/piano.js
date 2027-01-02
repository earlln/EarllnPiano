// Plays a MIDI file with recorded piano notes (Salamander Grand Piano, see NOTICE.txt)
// through Web Audio, in place of Android's own MIDI synthesizer. The notes come in
// piano-samples.js (one loudness, mono), loaded the first time something is played; or,
// once the app has downloaded it, from the high-quality pack (five loudnesses, stereo),
// of which only the notes a score uses are decoded.
//
// PianoPlayer.start(midiBase64, fromMs, melody, onEnd) plays from [fromMs] into the file;
// position() is where playing is, in ms into the file; pause(), resume() and stop().
// Channel 16 (index 15) of the file is the metronome: it gets a short click, not a note.
(function () {
  var ctx = null, out = null, buffers = null, loading = null;
  // The high-quality pack: its manifest (with base, where its files are served), and the
  // notes decoded from it so far, by "v<layer>/note".
  var hq = undefined, hqBuffers = {}, hqLoading = null, hqFailed = false;
  var clickHi = null, clickLo = null;
  var events = [], next = 0, endMs = 0;
  var t0 = 0, from = 0, running = false, pausedAt = null, melodyOn = true;
  var timer = null, sounding = [], onEnd = null;
  // How playing ends when a Fine ends it (see setPlan).
  var plan = null;
  /**
   * How playing is stretched against the sound's own time, for rit. and fermatas: from
   * pts[i] on (ms of the sound), each ms lasts s[i] ms; cum[i] is how long pts[i] is in.
   * Null: as made. Everything else (where playing is, loops, the Fine) stays in the sound's time.
   */
  var warp = null;
  function seg(list, v) {
    var lo = 0, hi = list.length - 1;
    if (v < list[0]) return -1;
    while (lo < hi) { var mid = (lo + hi + 1) >> 1; if (list[mid] <= v) lo = mid; else hi = mid - 1; }
    return lo;
  }
  function stretched(t) {
    if (!warp) return t;
    var i = seg(warp.pts, t);
    if (i < 0) return t;
    return warp.cum[i] + (t - warp.pts[i]) * warp.s[i];
  }
  function unstretched(r) {
    if (!warp) return r;
    var i = seg(warp.cum, r);
    if (i < 0) return r;
    return warp.pts[i] + (r - warp.cum[i]) / warp.s[i];
  }
  // The chord accompaniment goes through its own volume, turned as it plays.
  var chordOut = null, chordLevel = 1;
  function chordBus() {
    if (!chordOut) {
      chordOut = ctx.createGain();
      chordOut.gain.value = chordLevel;
      chordOut.connect(out);
    }
    return chordOut;
  }
  // Measures played over and over: {start, end} in ms (end null: the end of the sound).
  var loop = null;
  // A measure of clicks before playing starts: {beats, ms}; used by the next start only.
  var countIn = null;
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
            raw.push({ tick: tick, endTick: tick, note: note, vel: vel, ch: ch, tr: t });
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
      return { ms: toMs(r.tick), end: toMs(Math.max(r.endTick, r.tick)), note: r.note, vel: r.vel, ch: r.ch, tr: r.tr };
    });
    notes.sort(function (x, y) { return x.ms - y.ms || y.note - x.note; });
    humanize(notes);
    return notes;
  }

  /**
   * Scores read from photos carry no loudness marks, so every note comes at one velocity.
   * Played like a person would: the tune (the top note of the first staff) a little out,
   * what is under it softer, longer notes leant on a touch, and no two notes quite alike.
   */
  function humanize(notes) {
    var first = null;
    for (var i = 0; i < notes.length; i++) if (notes[i].ch !== 15 && (first === null || notes[i].tr < first)) first = notes[i].tr;
    var seed = 7;
    function wobble() { seed = (seed * 16807) % 2147483647; return (seed / 2147483647) * 2 - 1; }
    for (var j = 0; j < notes.length; j++) {
      var e = notes[j];
      if (e.ch === 15) continue;
      var top = true;
      for (var k = j - 1; k >= 0 && notes[k].ms > e.ms - 25; k--) {
        if (notes[k].ch !== 15 && notes[k].tr === e.tr && notes[k].note > e.note) { top = false; break; }
      }
      var v = e.vel;
      if (e.tr === first && top) v += 4; else v -= 14;
      var len = e.end - e.ms;
      if (len > 900) v += 4; else if (len < 200) v -= 4;
      v += Math.round(wobble() * 5);
      e.vel = Math.max(24, Math.min(124, v));
    }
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

  // ---- the high-quality pack ----

  /** The pack's manifest, if the app has one installed; asked of the app once. */
  function pack() {
    if (hq !== undefined) return hq;
    hq = null;
    try {
      var json = window.Notation && window.Notation.pianoPack ? window.Notation.pianoPack() : '';
      if (json) hq = JSON.parse(json);
    } catch (e) { hq = null; }
    return hq;
  }

  /** A sampled note near [note], and how far to move it. */
  function hqNote(note) {
    var best = hq.notes[0];
    for (var i = 1; i < hq.notes.length; i++) if (Math.abs(hq.notes[i] - note) < Math.abs(best - note)) best = hq.notes[i];
    return best;
  }

  /** The loudness layer recorded nearest [vel]: layer L of sixteen is about velocity 8L. */
  function hqLayer(vel) {
    var best = hq.layers[0];
    for (var i = 1; i < hq.layers.length; i++) if (Math.abs(hq.layers[i] * 8 - vel) < Math.abs(best * 8 - vel)) best = hq.layers[i];
    return best;
  }

  function hqKeys(list) {
    var want = {};
    for (var i = 0; i < list.length; i++) {
      var e = list[i];
      if (e.ch === 15) continue;
      want['v' + hqLayer(e.vel) + '/' + hqNote(e.note)] = true;
      // The pack's key-release noises are not played: recorded far louder than the notes,
      // they came out as a swish after every note.
    }
    return Object.keys(want);
  }

  /** Decodes what [list] needs from the pack, and lets go of what it does not. */
  function loadHq(list) {
    var keys = hqKeys(list), keep = {};
    for (var i = 0; i < keys.length; i++) keep[keys[i]] = true;
    for (var k in hqBuffers) if (!keep[k]) delete hqBuffers[k];
    var missing = keys.filter(function (key) { return !hqBuffers[key]; });
    hqLoading = Promise.all(missing.map(function (key) {
      return fetch(hq.base + key + '.mp3')
        .then(function (r) { if (!r.ok) throw new Error(key); return r.arrayBuffer(); })
        .then(function (b) { return new Promise(function (ok, fail) { ctx.decodeAudioData(b, ok, fail); }); })
        .then(function (buf) { hqBuffers[key] = buf; });
    }));
    return hqLoading;
  }

  /** Readies the notes [list] needs: from the pack if there is one, else the built-in ones. */
  function ready(list) {
    if (pack() && !hqFailed) {
      return loadHq(list).catch(function () {
        // A pack that cannot be read: play with the built-in notes instead.
        hqFailed = true;
        return load();
      });
    }
    return load();
  }

  function useHq() { return hq && !hqFailed; }

  function sound(e, when, lasts) {
    var src = ctx.createBufferSource(), g = ctx.createGain();
    var dur = Math.max(0.05, (lasts === undefined ? e.end - e.ms : lasts) / 1000);
    if (e.ch === 15) {
      src.buffer = e.vel >= 120 ? clickHi : clickLo;
      g.gain.value = 0.9;
      src.connect(g); g.connect(ctx.destination);
      src.start(when);
      return;
    }
    // Channel 15 (14 from 0) is the chord accompaniment, played with the tune off too.
    if (!melodyOn && e.ch !== 14) return;
    var level, damp;
    var layer = useHq() ? hqLayer(e.vel) : 0, at = useHq() ? hqNote(e.note) : 0;
    var hqBuf = useHq() ? hqBuffers['v' + layer + '/' + at] : null;
    if (hqBuf) {
      src.buffer = hqBuf;
      src.playbackRate.value = Math.pow(2, (e.note - at) / 12);
      // The layer is already as loud as it was played; this only evens out the step.
      level = 0.75 * Math.pow(e.vel / (layer * 8), 0.8);
      damp = 0.16;
    } else {
      if (!buffers) return;
      var s = nearest(e.note);
      src.buffer = s.buffer;
      src.playbackRate.value = Math.pow(2, (e.note - s.note) / 12);
      level = Math.pow(e.vel / 127, 1.6) * 1.1;
      damp = 0.1;
    }
    g.gain.setValueAtTime(level, when);
    // Let go when the note ends: the string is damped over a short moment.
    g.gain.setTargetAtTime(0, when + dur, damp);
    src.connect(g); g.connect(e.ch === 14 ? chordBus() : out);
    src.start(when);
    src.stop(when + dur + 1.2);
    var item = { src: src, gain: g, stop: when + dur + 1.2 };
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

  function countClick(high, when) {
    if (!clickHi || !clickLo) return;
    var src = ctx.createBufferSource(), g = ctx.createGain();
    src.buffer = high ? clickHi : clickLo;
    g.gain.value = 0.9;
    src.connect(g); g.connect(ctx.destination);
    src.start(when);
    var item = { src: src, gain: g, stop: when + 0.3 };
    sounding.push(item);
    src.onended = function () { var i = sounding.indexOf(item); if (i >= 0) sounding.splice(i, 1); };
  }

  function position() {
    if (pausedAt !== null) return pausedAt;
    if (!running || !ctx) return -1;
    return Math.max(from, unstretched(stretched(from) + (ctx.currentTime - t0) * 1000));
  }

  /** While a count-in is being clicked, how long until the music starts (ms); else 0. */
  function leadIn() {
    if (pausedAt !== null || !running || !ctx) return 0;
    return Math.max(0, (t0 - ctx.currentTime) * 1000);
  }

  /** Schedules what sounds in the next moment, and ends when everything has sounded. */
  function tick() {
    if (!running) return;
    var now = position();
    while (next < events.length && events[next].ms < now + LOOK_MS) {
      var e = events[next++];
      if (e.ms < from - 1) continue;
      sound(e, t0 + (stretched(e.ms) - stretched(from)) / 1000, stretched(e.end) - stretched(e.ms));
    }
    if (loop && now >= (loop.end === null ? endMs + 200 : loop.end)) {
      silence();
      begin(loop.start);
      return;
    }
    // A D.S. al Fine: at the ending it skips, go back to the Fine's measure; stop after it.
    if (plan) {
      if (plan.spliceAt !== null && !plan.spliced && now >= plan.spliceAt) {
        plan.spliced = true;
        silence();
        begin(plan.resumeFrom);
        return;
      }
      if ((plan.spliceAt === null || plan.spliced) && now >= plan.end) {
        var finished = onEnd;
        api.stop();
        if (finished) finished();
        return;
      }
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
    if (countIn && countIn.beats > 0 && countIn.ms > 0) {
      // Clicks, the first one higher, then the music a measure later.
      for (var c = 0; c < countIn.beats; c++) countClick(c === 0, t0 + c * countIn.ms / 1000);
      t0 += countIn.beats * countIn.ms / 1000;
    }
    countIn = null;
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
    return ready(events).then(function () {
      if (api._token === token && pausedAt !== null) begin(pausedAt);
    });
  }

  var api = {
    /** The app downloaded or removed the high-quality pack: ask for it again on next play. */
    packChanged: function () { hq = undefined; hqBuffers = {}; hqFailed = false; },

    /** Loads the recorded notes ahead of time, so the first play starts at once. */
    prepare: function (midi) {
      try {
        setUp();
        ready(midi ? readMidi(bytes(midi)) : []);
      } catch (e) { /* tried again on play */ }
    },

    start: function (midi, fromMs, melody, done, count) {
      api.stop();
      countIn = count || null;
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

    /** Sounds one key, as a keyboard being pressed does (MIDI [note]). */
    tap: function (note) {
      try {
        setUp();
        if (ctx.state === 'suspended') ctx.resume();
        var e = { note: note, vel: 92, ms: 0, end: 700, ch: 0 };
        load().then(function () {
          var was = melodyOn;
          melodyOn = true;
          sound(e, ctx.currentTime + 0.02);
          melodyOn = was;
        });
      } catch (x) { /* silent */ }
    },

    position: position,
    leadIn: leadIn,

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

    /**
     * Where playing ends short of the file's end (a Fine): at [end] ms; with [spliceAt], first
     * going back from there to [resumeFrom]. Null: played to the end. Set after start().
     */
    /** Plays {start, end} (ms) over and over; null: no more. Set after start(). */
    /** How loud the chord accompaniment is: 0 to 1.5, at once, notes sounding too. */
    setChordLevel: function (level) {
      chordLevel = Math.max(0, Math.min(1.5, +level || 0));
      if (chordOut) chordOut.gain.setTargetAtTime(chordLevel, ctx.currentTime, 0.05);
    },

    /** Stretches playing as [w] says ({pts, s}: from pts[i] ms on, s[i] ms a ms); null: as made. Set after start(). */
    setWarp: function (w) {
      if (!w || !w.pts || !w.pts.length) { warp = null; return; }
      var cum = [0], pts = [0], s = [1];
      for (var i = 0; i < w.pts.length; i++) {
        if (w.pts[i] <= pts[pts.length - 1]) { s[s.length - 1] = w.s[i]; continue; }
        cum.push(cum[cum.length - 1] + (w.pts[i] - pts[pts.length - 1]) * s[s.length - 1]);
        pts.push(w.pts[i]);
        s.push(w.s[i]);
      }
      warp = { pts: pts, cum: cum, s: s };
    },

    setLoop: function (l) {
      loop = l && l.start !== null && l.start !== undefined ? { start: l.start, end: l.end === undefined ? null : l.end } : null;
    },

    setPlan: function (p) {
      plan = p ? { spliceAt: p.spliceAt === undefined ? null : p.spliceAt, resumeFrom: p.resumeFrom, end: p.end, spliced: !!p.spliced } : null;
    },

    stop: function () {
      plan = null;
      warp = null;
      loop = null;
      countIn = null;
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
