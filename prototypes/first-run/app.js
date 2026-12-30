// PROTOTYPE, throwaway. See index.html for the question it answers.
{
const $ = (s, el = document) => el.querySelector(s), $$ = (s, el = document) => [...el.querySelectorAll(s)];
const phone = $('#phone'), screen = $('#screen'), tour = $('#tour'), hole = $('#hole'), ring = $('#ring'), tip = $('#tip'), android = $('#android');
const sea = new SeaView($('#sea'));
const icon = (d, s = 24) => `<svg width="${s}" height="${s}" viewBox="0 0 24 24" aria-hidden="true"><path d="${d}"/></svg>`;
const CHECK = 'M5 13l4 4 10-10', BACK = 'M15 5l-7 7 7 7', PLUS = 'M12 5v14M5 12h14';
const BOAT = '<svg width="20" height="20" viewBox="0 0 48 48" aria-hidden="true"><path d="M24 8L37 27H11zM5 30H43L35 41H13z"/></svg>';
const dots = (n, at) => `<div class="dots" aria-hidden="true">${Array.from({ length: n }, (_, i) => `<i class="${i === at ? 'on' : ''}"></i>`).join('')}</div>`;

/* ---------- Everything the prototype remembers ---------- */
const fresh = () => ({ introDone: false, perms: {}, autoSeen: false, group: null, tourDone: false });
let state = fresh(), at = '', timers = [];
const later = (fn, ms) => timers.push(setTimeout(fn, ms));
const stopTimers = () => { timers.forEach(clearTimeout); timers = []; };

/* ---------- Sound: the zen loop throughout, a bowl, and the win chime ---------- */
let audio, master, muted = false;
const loaded = {};
async function sound() {
  if (audio) { audio.resume(); return; }
  audio = new AudioContext(); master = audio.createGain(); master.gain.value = muted ? 0 : 1; master.connect(audio.destination);
  await Promise.all(['zen', 'bowl', 'win'].map(async n => {
    try { loaded[n] = await audio.decodeAudioData(await (await fetch(`sound/${n}.mp3`)).arrayBuffer()); } catch (e) { console.warn('sound', n, e); }
  }));
  if (!loaded.zen) return;
  const s = audio.createBufferSource(), g = audio.createGain();
  s.buffer = loaded.zen; s.loop = true; g.gain.value = 0; g.gain.linearRampToValueAtTime(.32, audio.currentTime + 6);
  s.connect(g).connect(master); s.start();
}
function chime(n, level) {
  if (!audio || !loaded[n]) return;
  const s = audio.createBufferSource(), g = audio.createGain();
  s.buffer = loaded[n]; g.gain.value = level; s.connect(g).connect(master); s.start();
}
const tick = () => { try { navigator.vibrate?.(14); } catch { /* not on this device */ } };
document.addEventListener('visibilitychange', () => audio && (document.hidden ? audio.suspend() : audio.resume()));

/* ---------- Moving between pages ---------- */
// Each new page ignores taps while it arrives, so a double tap can't answer something not yet seen.
let calmUntil = 0;
const settle = ms => { calmUntil = performance.now() + ms; };
phone.addEventListener('click', e => { if (performance.now() < calmUntil) { e.stopPropagation(); e.preventDefault(); } }, true);
function put(html, kind, down) {
  $$('.page,.app', screen).forEach(el => { el.classList.toggle('fall', !!down); el.classList.add('out'); el.inert = true; setTimeout(() => el.remove(), 400); });
  const el = document.createElement('div');
  el.className = kind; el.innerHTML = html;
  screen.append(el); settle(650);
  return el;
}
const riser = () => { let i = 0; return (css = '') => `rise" style="--i:${i++};${css}`; };

const STEPS = { start: start, intro: () => intro(0), setup: () => setup(), tour: () => home(true), home: () => home(false) };
function go(name, down) {
  stopTimers(); closeTour(); android.hidden = true; at = name;
  STEPS[name](down); showState();
}

/* ---------- Before Sip: a browser needs a tap before it may play sound ---------- */
function start() {
  sea.show('low'); sea.warm(['welcome', 'morning', 'dawn', 'dusk']);
  const r = riser(), el = put(`<div class="gap"></div><p class="head ${r()}">Turn your sound on, low.</p>
    <p class="sub ${r()}">This stands in for tapping Sip’s icon. The app itself won’t have this page.</p>
    <div class="gap"></div><button class="pill ${r()}">Open Sip</button><div style="height:24px"></div>`, 'page');
  $('button', el).onclick = () => { sound(); go('intro'); };
}

/* ---------- Part 1: the intro ---------- */
const INTRO = [
  { sea: 'welcome', html: r => `<div style="height:26px"></div><h2 class="hero ${r()}">sip</h2><p class="sub ${r('margin-top:4px')}">A little at a time.</p><div class="gap"></div>
    <p class="head"><span class="${r()}">Social media in sips,</span><span class="${r()}">not binges.</span></p>`, shade: true },
  { sea: 'morning', html: r => `<div class="gap" style="flex:1.7"></div><p class="head"><span class="${r()}">Feeds never end.</span><span class="${r()}">Your time does.</span></p>
    <p class="sub ${r()}">We’re here to help you scroll less, and live more.</p><div class="gap"></div>` },
  { sea: 'dawn', html: r => `<div style="height:30px"></div><p class="head ${r()}">Sip, then rest.</p>
    <p class="sub ${r()}">Not a lockout. Short sessions, with a real rest after each one.</p>
    <div class="card tide ${r()}"><div><b id="tideName">10-minute session</b><span class="quiet" id="tideSay">open</span></div><div class="water" id="water"><i></i></div></div><div class="gap"></div>`, run: tideDemo },
  { sea: 'low', html: r => `<div style="height:22px"></div><p class="head ${r()}">Your chats stay open.</p>
    <p class="sub ${r()}">On Instagram, only the feed rests. Your messages never do.</p>
    <div class="card insta ${r()}"><div class="feed"><div class="posts">${'<i></i>'.repeat(6)}</div><div class="tideover"><span>The feed is resting</span><span class="mini">Back to chats</span></div></div>
      <div class="chat"><span class="face">M</span><div><b>Maya</b><span class="quiet">Dinner at 8?</span></div><i></i></div>
      <div class="chat"><span class="face b">S</span><div><b>Sam</b><span class="quiet">Sent you a photo</span></div></div></div><div class="gap"></div>` },
];
let page = 0, turnedAt = 0;
function intro(n, down) {
  stopTimers(); page = n; at = 'intro'; turnedAt = performance.now();
  const p = INTRO[n], last = n === INTRO.length - 1, r = riser();
  sea.show(p.sea);
  const el = put(p.html(r) + dots(INTRO.length, n) + (last ? `<button class="pill ${r()}">Set up Sip</button><div style="height:14px"></div>` : `<div class="foot">Tap or swipe up</div>`), 'page' + (p.shade ? ' shade' : ''), down);
  if (last) $('.pill', el).onclick = e => { e.stopPropagation(); state.introDone = true; go('setup'); };
  p.run?.(el); showState();
}
function turn(by) {
  // A page can't be skipped by accident with a double tap.
  if (at !== 'intro' || performance.now() - turnedAt < 550) return;
  const n = page + by;
  if (n >= 0 && n < INTRO.length) { tick(); intro(n, by < 0); }
}
let downY = null;
screen.addEventListener('pointerdown', e => { downY = e.clientY; });
screen.addEventListener('pointerup', e => {
  if (at !== 'intro' || downY === null) return;
  const d = e.clientY - downY; downY = null;
  if (e.target.closest('button')) return;
  if (d < -40) turn(1); else if (d > 40) turn(-1);
});
screen.addEventListener('click', e => { if (!e.target.closest('button')) turn(1); });
screen.addEventListener('wheel', e => { if (at === 'intro' && Math.abs(e.deltaY) > 20) turn(Math.sign(e.deltaY)); }, { passive: true });
addEventListener('keydown', e => {
  if (e.target.closest?.('#menu,input')) return;
  if (['ArrowUp', 'ArrowRight', ' '].includes(e.key) && !e.target.closest?.('button')) turn(1);
  if (['ArrowDown', 'ArrowLeft'].includes(e.key)) turn(-1);
});

function tideDemo(el) {
  const name = $('#tideName', el), say = $('#tideSay', el), water = $('#water', el), fill = $('i', water);
  const began = performance.now() + 1100; let rung = false;
  if (sea.still) { name.textContent = '10-minute session, 30-minute cooldown'; say.textContent = ''; fill.style.transform = 'scaleX(.25)'; return; }
  const frame = now => {
    if (!el.isConnected || el.classList.contains('out')) return;
    requestAnimationFrame(frame);
    const t = Math.max(0, now - began) % 9500, resting = t > 4600;
    name.textContent = resting ? '30-minute cooldown' : '10-minute session';
    say.textContent = resting ? 'resting' : 'open';
    water.classList.toggle('rest', resting);
    fill.style.transform = `scaleX(${resting ? Math.min(1, (t - 4600) / 4400) : 1 - Math.min(1, t / 4200)})`;
    if (resting && !rung) { rung = true; chime('bowl', .5); }
  };
  requestAnimationFrame(frame);
}

/* ---------- Part 2: setup ---------- */
const logo = `<span class="logo">${BOAT}</span>`, other = '<span class="logo none"></span>', sw = '<span class="sw"></span>';
const PERMS = [
  { id: 'blocking', name: 'Accessibility', head: 'Let Sip know which app is open', say: 'So it can time your sessions, and block the app when time is up.', on: 'Sip is on',
    extra: `<div class="card see"><b>How it works</b><span>Sip uses Android’s Accessibility service to know which app is open and block it when your time is up. In Instagram, it also checks which screen is open, so your chats stay free. During a rest, it closes a resting app’s floating window.</span><span>It never reads or saves your messages. Sip keeps how long you use the apps you choose. That stays on this phone, and Sip has no internet access.</span></div>`,
    guide: 'Turn on Sip in 4 steps', act: 'Open Accessibility settings',
    steps: [['Tap <b>Downloaded apps</b>.', 'On some phones it’s “Installed apps”, or Sip is already in the list.'], [`Tap <b>Sip</b>.`], ['Turn on the switch at the top.'], ['Tap <b>Allow</b>, then go back to Sip.']],
    lost: 'Can’t see Sip? Scroll to the bottom of the Accessibility page.' },
  { id: 'notify', name: 'Notifications', head: 'Let Sip speak up, softly', say: 'A quiet chime 2 minutes before a session ends, and another when your rest is over.',
    act: 'Allow notifications', steps: [['Android asks if Sip can send notifications.'], ['Tap <b>Allow</b>.']],
    lost: 'No question appeared? Sip opens its notification settings instead. Turn on the first switch.' },
  { id: 'battery', name: 'Run in the background', head: 'Keep Sip awake', say: 'Phones close apps to save battery. Without this, Sip can fall asleep in the middle of your session.',
    act: 'Open battery settings', steps: [['Tap <b>Not optimized</b> at the top, then <b>All apps</b>.', 'Skip this if you already see every app.'], ['Scroll to <b>Sip</b> and tap it.'], ['Choose <b>Don’t optimize</b>, then <b>Done</b>.'], ['Go back to Sip.']],
    lost: 'Long list? It’s in alphabetical order, so look under S.' },
  { id: 'overlay', name: 'Show over other apps', head: 'Let Sip show your rest screen', say: 'So a calm screen can appear over an app the moment your session ends.',
    act: 'Open the settings', steps: [['Scroll to <b>Sip</b> and tap it.', 'Some phones call this page “Appear on top”.'], ['Turn on the switch.'], ['Go back to Sip.']],
    lost: 'Long list? It’s in alphabetical order, so look under S.' },
];
function setup() {
  stopTimers(); at = 'setup'; android.hidden = true; sea.show('dusk');
  const i = PERMS.findIndex(p => !state.perms[p.id]);
  if (i < 0) return state.autoSeen ? go('tour') : autoLaunch();
  const p = PERMS[i];
  // Accessibility explains itself and asks first. What to press comes on the next page, so neither is long.
  if (!p.extra) return guide(p, i);
  const r = riser(), el = put(`<p class="quiet ${r()}">${i + 1} of ${PERMS.length}</p><h2 class="head ${r()}">${p.head}</h2><p class="say ${r()}">${p.say}</p><div class="${r()}">${p.extra}</div>
    <div class="gap"></div><div class="do ${r()}"><button class="pill">I agree, show me how</button><button class="plain">Not now</button></div>`, 'page setup');
  $('.pill', el).onclick = () => guide(p, i);
  $('.plain', el).onclick = sorry;
  showState();
}
const stepList = (steps, r) => `<ol class="steps">${steps.map(([t, small]) => `<li class="${r()}"><span>${t}${small ? `<small>${small}</small>` : ''}</span></li>`).join('')}</ol>`;
function guide(p, i) {
  const r = riser(), el = put(`<p class="quiet ${r()}">${i + 1} of ${PERMS.length}</p><h2 class="head ${r()}">${p.guide || p.head}</h2><p class="say ${r()}">${p.guide ? 'Here’s what to press once Android’s settings open.' : p.say}</p>
    ${stepList(p.steps, r)}<p class="lost ${r()}">${p.lost}</p><div class="gap"></div><div class="do ${r()}"><button class="pill">${p.act}</button><button class="plain">Not now</button></div>`, 'page setup');
  $('.pill', el).onclick = () => openAndroid(p, el);
  $('.plain', el).onclick = sorry;
  showState();
}
function autoLaunch() {
  const r = riser();
  const el = put(`<p class="quiet ${r()}">One more thing for some phones</p><h2 class="head ${r()}">Does your phone have “Auto launch”?</h2>
    <p class="say ${r()}">Some phones, like realme, close apps anyway. If yours has these switches, turn both on for Sip.</p>
    ${stepList([['Tap <b>Open App info</b> below.'], ['Tap <b>Battery usage</b>.'], ['Turn on <b>Allow background activity</b> and <b>Allow auto launch</b>.'], ['Go back to Sip.']], r)}<p class="lost ${r()}">Can’t see these? Your phone may not have them. Just continue.</p><div class="gap"></div>
    <div class="do ${r()}"><button class="pill">Continue</button><button class="plain">Open App info</button></div>`, 'page setup');
  $('.pill', el).onclick = () => { state.autoSeen = true; go('tour'); };
  $('.plain', el).onclick = () => {
    const page = (title, body) => { settle(400); android.className = ''; android.innerHTML = `<p class="note">Stand-in for Android’s settings</p><h2>${title}</h2>${body}<button class="leave">Back to Sip</button>`; $('.leave', android).onclick = () => { android.hidden = true; }; };
    page('App info', '<button class="row"><span>Battery usage</span></button><button class="row" disabled><span>Storage</span></button>');
    android.hidden = false;
    $('.row', android).onclick = () => {
      page('Battery usage', ['Allow background activity', 'Allow auto launch'].map(n => `<button class="row"><span>${n}</span>${sw}</button>`).join(''));
      $$('.row', android).forEach(b => { b.onclick = () => $('.sw', b).classList.toggle('on'); });
    };
  };
  showState();
}
function sorry() {
  stopTimers(); at = 'setup'; android.hidden = true; sea.show('low');
  const need = PERMS.find(p => !state.perms[p.id]);
  const r = riser(), el = put(`<div class="gap"></div><h2 class="head ${r()}">We’re sorry to stop here.</h2>
    <p class="sub ${r()}">Sip needs “${need.name}” to give you rests you can count on. Without it, we can’t help the way we’d want to.</p>
    <p class="sub ${r()}">Everything Sip keeps stays on your phone.</p><div class="gap"></div>
    <button class="pill ${r()}">Turn it on</button><p class="quiet ${r('margin:16px 0 34px')}">Whenever you’re ready, we’ll be here.</p>`, 'page');
  $('.pill', el).onclick = setup;
}
function openAndroid(p, el) {
  const row = (name, small, mark) => `<button class="row">${logo}<span>${name}<small>${small}</small></span>${mark}</button>`;
  const off = n => `<button class="row" disabled>${other}<span>${n}</span></button>`;
  const page = (title, body) => { settle(400); android.className = ''; android.innerHTML = `<p class="note">Stand-in for Android’s settings</p><h2>${title}</h2>${body}<button class="leave">Back to Sip</button>`; $('.leave', android).onclick = () => { android.hidden = true; $('.say', el).textContent = 'It isn’t on yet. Here are the steps again.'; }; };
  const ask = (title, body, yes, no, ok, bad) => {
    settle(400); android.className = 'dialog'; android.innerHTML = `<div class="sheet" role="dialog"><b>${title}</b><p>${body}</p><button class="yes">${yes}</button><button class="no">${no}</button></div>`;
    $('.yes', android).onclick = ok; $('.no', android).onclick = bad;
  };
  const won = () => {
    android.hidden = true; state.perms[p.id] = true; tick(); showState(); settle(1500);
    const d = document.createElement('div'); d.className = 'done'; d.innerHTML = `<i>${icon(CHECK, 46)}</i><p class="rise">${p.on || p.name + ' is on'}</p>`; screen.append(d); later(() => d.remove(), 1500);
    later(setup, 1500);
  };
  // It's on. Only going back is left, as on a real phone.
  const ready = (title, body) => { page(title, body); const b = $('.leave', android); b.classList.add('go'); b.onclick = won; };
  const pick = '.row:not(:disabled)', on = sw.replace('sw', 'sw on');
  if (p.id === 'notify') ask('Allow Sip to send you notifications?', '', 'Allow', 'Don’t allow', won, sorry);
  if (p.id === 'blocking') {
    page('Accessibility', off('Screen reader') + off('Display size') + '<button class="row"><span>Downloaded apps</span></button>');
    $(pick, android).onclick = () => {
      page('Downloaded apps', row('Sip', 'Off', ''));
      $(pick, android).onclick = () => {
        page('Sip', `<button class="row"><span>Use Sip</span>${sw}</button>`);
        $(pick, android).onclick = () => ask('Allow Sip to have full control of your phone?', 'Android asks this for every app that uses Accessibility.', 'Allow', 'Deny', () => ready('Sip', `<button class="row" disabled><span>Use Sip</span>${on}</button>`), sorry);
      };
    };
  }
  if (p.id === 'battery') {
    page('Battery optimization', '<button class="row"><span>Not optimized</span>▾</button>' + off('Phone') + off('Clock'));
    $(pick, android).onclick = () => {
      page('Battery optimization', '<button class="row" disabled><span>All apps</span>▾</button>' + off('Calendar') + off('Camera') + row('Sip', 'Optimized', '') + off('Wallet'));
      $(pick, android).onclick = () => ask('Sip', 'Choose how Android treats Sip in the background.', 'Don’t optimize, then Done', 'Optimize', () => ready('Battery optimization', `<button class="row" disabled>${logo}<span>Sip<small>Not optimized</small></span></button>`), sorry);
    };
  }
  if (p.id === 'overlay') {
    page('Display over other apps', off('Camera') + off('Phone') + row('Sip', 'Not allowed', ''));
    $(pick, android).onclick = () => {
      page('Sip', `<button class="row"><span>Allow display over other apps</span>${sw}</button>`);
      $(pick, android).onclick = () => ready('Sip', `<button class="row" disabled><span>Allow display over other apps</span>${on}</button>`);
    };
  }
  android.hidden = false;
}

/* ---------- Home and the group editor ---------- */
const SOCIAL = [['Instagram', '#a8456f'], ['TikTok', '#1d1f24'], ['YouTube', '#b23a34'], ['X', '#2b2f33'], ['Facebook', '#3b62a8'], ['Snapchat', '#b9a336'], ['Reddit', '#c0552f'], ['Pinterest', '#9d2f3a']];
// As long as a real phone's list, so scrolling and searching can be judged.
const OTHERS = 'Alarm,Authenticator,Bank,Books,Browser,Calculator,Calendar,Camera,Chess,Clock,Cloud Drive,Compass,Contacts,Docs,Duo Lessons,Email,Files,Fitness,Flights,Food Delivery,Gallery,Games,Health,Keyboard,Maps,Messages,Music,News,Notes,Phone,Photos,Podcasts,Radio,Recorder,Rides,Scanner,Settings,Shopping,Sports,Tasks,Translate,TV Remote,Video Calls,Wallet,Weather,Wi-Fi Tools'.split(',').map((n, i) => [n, ['#4a7a86', '#5d6b70', '#4c8a63', '#6b5a86', '#8a6b4c'][i % 5]]);
const APPS = [...SOCIAL, ...OTHERS];
const tile = n => `<span class="tile" style="background:${APPS.find(a => a[0] === n)[1]}">${n[0]}</span>`;
const TABS = [['Groups', 'M6 4h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM15 4h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2h-3a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM6 13h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2zM15 13h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2h-3a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2z'], ['Progress', 'M5 20v-7M12 20V5M19 20v-10'], ['Settings', 'M12 9a3 3 0 1 1 0 6 3 3 0 0 1 0-6zM12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M18.4 5.6l-2.1 2.1M7.7 16.3l-2.1 2.1']];
const esc = s => s.replace(/[&<>"']/g, c => `&#${c.charCodeAt(0)};`);
function home(touring) {
  sea.show('morning');
  const g = state.group;
  const el = put(`<div class="bar"><b>sip</b><button class="ico" id="add" aria-label="New group">${icon(PLUS, 26)}</button></div>
    <div class="today"><span class="quiet">Today</span><b>0 min</b><span class="quiet">Your first day at sea</span></div>
    <div class="homecards"><div class="card stats">${[['Sessions', 0], ['Cooldowns', 0], ['Streak', '0 days'], ['Tokens', '2 left']].map(s => `<span><small>${s[0]}</small><b>${s[1]}</b></span>`).join('')}</div>
    ${g ? `<div class="card group" id="group"><div><span class="stack">${g.apps.slice(0, 3).map(tile).join('')}</span><span class="n"><b>${esc(g.name)}</b><span class="quiet">${g.session} min sessions</span></span><span class="t"><b>${g.session}:00</b><span class="quiet">ready</span></span></div><div class="line"><i></i></div></div>`
      : `<button class="card cta" id="create"><b>Create your first group</b><span class="quiet">Pick apps that share one session timer.</span></button>`}</div>
    <div class="card tabs">${TABS.map(t => `<span>${icon(t[1], 22)}${t[0]}</span>`).join('')}</div>`, 'app');
  const open = () => { tick(); if (touring) hideTip(); editor(touring); };
  if ($('#create', el)) $('#create', el).onclick = open;
  $('#add', el).onclick = open;
  if (!touring) return;
  if (g) later(() => step(4, $('#group', el)), 550);
  else later(() => step(0, $('#add', el)), 650);
}
function editor(touring) {
  stopTimers(); sea.show('dusk');
  let picked = new Set();
  const range = (id, label, min, max, st, v) => `<label for="${id}"><span>${label}</span><em>Recommended</em><b>${v} min</b></label><input type="range" id="${id}" min="${min}" max="${max}" step="${st}" value="${v}">`;
  const el = put(`<div class="bar"><button class="ico" id="back" aria-label="Back">${icon(BACK)}</button><b class="mid">Social</b><button class="ico" id="save" aria-label="Save group" disabled style="color:var(--sand)">${icon(CHECK)}</button></div>
    <div class="body" id="body"><input class="field" id="name" value="Social" maxlength="24" aria-label="Group name">
    <div class="card times" id="times">${range('session', 'Session', 1, 60, 1, 10)}${range('cool', 'Cooldown', 5, 240, 5, 30)}<p class="quiet" id="reset"></p></div>
    <div class="apps" id="apps"><input class="field" id="find" placeholder="Search all your apps" aria-label="Search all your apps"><div class="grid"></div></div></div>`, 'app edit' + (touring ? ' still' : ''));
  const body = $('#body', el), grid = $('.grid', el), save = $('#save', el), name = $('#name', el);
  const draw = q => {
    const found = list => list.filter(a => a[0].toLowerCase().includes(q.trim().toLowerCase()));
    const part = (title, list) => list.length ? `<p class="quiet">${title}</p>` + list.map(a => `<button data-app="${a[0]}" aria-pressed="${picked.has(a[0])}">${tile(a[0])}<span class="tick">${icon(CHECK, 14)}</span>${a[0]}</button>`).join('') : '';
    grid.innerHTML = part('Social', found(SOCIAL)) + part('All other apps', found(OTHERS)) || '<p class="quiet">No apps match</p>';
  };
  const ready = () => { save.disabled = !picked.size || !name.value.trim(); const b = $('#tip button'); if (b && tip.dataset.step === '2') { b.disabled = !picked.size; $('#tip p').textContent = picked.size ? `${picked.size} picked` : TOUR[2].p; } };
  const paint = () => {
    [['session', 10], ['cool', 30]].forEach(([id, rec]) => { const i = $('#' + id, el), l = $(`label[for=${id}]`, el); $('b', l).textContent = `${i.value} min`; $('em', l).style.visibility = +i.value === rec ? '' : 'hidden'; i.style.setProperty('--p', `${(i.value - i.min) / (i.max - i.min) * 100}%`); });
    const m = $('#cool', el).value * 2;
    $('#reset', el).textContent = `Your session resets after ${m < 60 ? m + ' min' : m % 60 ? `${m / 60 | 0} h ${m % 60} min` : m === 60 ? '1 hour' : `${m / 60} hours`} away from these apps.`;
  };
  draw(''); paint();
  $('#find', el).oninput = e => { draw(e.target.value); if (el.classList.contains('choosing')) body.scrollTop = 0; };
  $('#times', el).oninput = paint;
  name.oninput = () => { $('.mid', el).textContent = name.value || 'New group'; ready(); };
  grid.onclick = e => { const b = e.target.closest('[data-app]'); if (!b) return; const a = b.dataset.app; picked.has(a) ? picked.delete(a) : picked.add(a); b.setAttribute('aria-pressed', picked.has(a)); ready(); };
  $('#back', el).onclick = () => home(false);
  save.onclick = () => {
    state.group = { name: name.value.trim(), session: +$('#session', el).value, cool: +$('#cool', el).value, apps: [...picked] };
    tick(); if (touring) hideTip(); showState(); home(touring);
  };
  if (!touring) return;
  // Picking apps gets the whole screen, with the card shrunk to a bar under the list.
  const pickApps = () => {
    el.classList.replace('still', 'choosing');
    step(2, body, () => { el.classList.replace('choosing', 'still'); body.style.marginBottom = ''; body.scrollTop = 0; step(3, save); },
      () => { body.style.marginBottom = `${tip.offsetHeight + 34}px`; measure(); ready(); });
  };
  later(() => step(1, $('#times', el), pickApps), 500);
}

/* ---------- Part 3: the tour ---------- */
const TOUR = [
  { b: 'Tap + to make your first group', p: 'A group is a few apps that share one timer.', hint: 'Tap the +' },
  { b: 'Choose your session and cooldown', p: '10 minutes in, 30 minutes of rest is a good start. You can change it later.', next: 'Continue' },
  { b: 'Pick the apps that pull you in', p: 'One is enough to begin.', next: 'Continue' },
  { b: 'That’s it. Save your group.', p: '', hint: 'Tap the tick' },
  { b: 'Your session time shows here', p: 'It only runs down while you’re in these apps.', hint: 'Tap anywhere', any: true },
  { b: 'You’re ready.', p: 'Now open one of your apps. We’ll chime softly before time is up.', next: 'Let’s go' },
];
let lit = null, onNext = null, anywhere = false, live = false;
function measure() {
  if (!lit) return;
  const f = phone.getBoundingClientRect(), t = lit.getBoundingClientRect(), small = t.width < 70;
  let pad = small ? 4 : 8, x = t.left - f.left - pad, y = t.top - f.top - pad, w = t.width + pad * 2, h = t.height + pad * 2;
  x = Math.max(6, x); y = Math.max(6, y); w = Math.min(w, f.width - x - 6); h = Math.min(h, f.height - y - 6);
  for (const el of [hole, ring]) Object.assign(el.style, { left: x + 'px', top: y + 'px', width: w + 'px', height: h + 'px', borderRadius: small ? '50%' : '24px' });
  ring.style.setProperty('--sx', 1 + 7 / w); ring.style.setProperty('--sy', 1 + 7 / h);
  // The card goes wherever there's more room, beside what's lit and never over it if it fits.
  const th = tip.offsetHeight, below = f.height - (y + h), top = below >= th + 28 || below >= y ? Math.min(y + h + 16, f.height - th - 12) : Math.max(12, y - th - 16);
  tip.style.top = top + 'px';
}
function step(n, target, next, after) {
  if (!target) return;
  const s = TOUR[n], first = tour.hidden;
  lit = target; onNext = next; anywhere = !!s.any; live = false;
  tour.classList.remove('none');
  tip.dataset.step = n; tip.className = 'hide';
  tip.innerHTML = `<b>${s.b}</b>${s.p ? `<p>${s.p}</p>` : ''}<div class="r">${dots(TOUR.length, n)}${s.next ? `<button>${s.next}</button>` : `<small>${s.hint}</small>`}</div>`;
  tour.hidden = false;
  if (first) { hole.style.transition = ring.style.transition = 'none'; measure(); hole.offsetWidth; hole.style.transition = ring.style.transition = ''; } else measure();
  $('button', tip)?.addEventListener('click', advance);
  after?.();
  later(() => { tip.className = 'show'; live = true; }, first ? 350 : 620);
}
function advance() { if (!live) return; tick(); live = false; tip.className = 'hide'; onNext?.(); }
function hideTip() { tip.className = 'hide'; live = false; }
function finish() {
  lit = null; live = anywhere = false; tour.classList.add('none');
  const f = phone.getBoundingClientRect();
  for (const el of [hole, ring]) Object.assign(el.style, { left: f.width / 2 + 'px', top: f.height * .4 + 'px', width: 0, height: 0 });
  const s = TOUR[5]; tip.dataset.step = 5; tip.className = 'hide';
  tip.innerHTML = `<b>${s.b}</b><p>${s.p}</p><div class="r">${dots(TOUR.length, 5)}<button>${s.next}</button></div>`;
  tip.style.top = f.height * .4 - tip.offsetHeight / 2 + 'px';
  later(() => { chime('win', .55); tip.className = 'show'; live = true; }, 700);
  $('button', tip).onclick = () => { if (!live) return; tick(); state.tourDone = true; go('home'); };
}
function closeTour() { tour.hidden = true; lit = onNext = null; live = anywhere = false; }
// While the tour is on, only what's lit can be touched. A tap elsewhere makes the card swell a little.
phone.addEventListener('click', e => {
  if (tour.hidden || !android.hidden || (tip.contains(e.target) && !(live && anywhere))) return;
  if (live && anywhere) { e.stopPropagation(); e.preventDefault(); tick(); live = false; tip.className = 'hide'; later(finish, 150); return; }
  if (live && lit?.contains(e.target)) return;
  e.stopPropagation(); e.preventDefault();
  if (!live) return;
  tip.className = ''; tip.offsetWidth; tip.className = 'nudge';
}, true);
phone.addEventListener('pointerdown', e => { if (!tour.hidden && !tip.contains(e.target) && !(live && lit?.contains(e.target))) e.preventDefault(); }, true);
phone.addEventListener('focusin', e => { if (!tour.hidden && lit && !tip.contains(e.target) && !lit.contains(e.target)) e.target.blur(); });
new ResizeObserver(() => { if (!tour.hidden && lit) measure(); }).observe(phone);

/* ---------- The reviewer's panel ---------- */
const JUMPS = [['Intro', 'intro'], ['Setup', 'setup'], ['Kind stop page', 'sorry'], ['Tour', 'tour'], ['Finished Home', 'home']];
$('#jumps').innerHTML = JUMPS.map(j => `<button data-j="${j[1]}">${j[0]}</button>`).join('');
const shut = () => { $('#menu').classList.remove('open'); $('#menuTab').setAttribute('aria-expanded', false); };
const allOn = () => ({ blocking: true, notify: true, battery: true, overlay: true });
$('#jumps').onclick = e => {
  const j = e.target.dataset.j; if (!j) return;
  sound(); shut(); state = fresh();
  if (j !== 'intro') state.introDone = true;
  if (j === 'tour' || j === 'home') { state.perms = allOn(); state.autoSeen = true; }
  if (j === 'home') { state.group = { name: 'Social', session: 10, cool: 30, apps: ['Instagram', 'TikTok'] }; state.tourDone = true; }
  if (j === 'sorry') { stopTimers(); closeTour(); sorry(); showState(); } else go(j);
};
$('#reopen').onclick = () => {
  sound(); shut();
  // The intro starts over, setup picks up at the missing permission, and the tour at step 1, or 5 once a group exists.
  go(!state.introDone ? 'intro' : PERMS.some(p => !state.perms[p.id]) || !state.autoSeen ? 'setup' : state.tourDone ? 'home' : 'tour');
};
$('#mute').onclick = () => {
  muted = !muted; if (master) master.gain.value = muted ? 0 : 1;
  $('#mute').textContent = muted ? 'Sound is off' : 'Sound is on'; $('#mute').setAttribute('aria-pressed', muted);
};
$('#menuTab').onclick = () => $('#menuTab').setAttribute('aria-expanded', $('#menu').classList.toggle('open'));
function showState() {
  $$('#jumps button').forEach(b => b.classList.toggle('on', b.dataset.j === at));
  const on = PERMS.filter(p => state.perms[p.id]).length;
  $('#state').textContent = `Intro ${state.introDone ? 'done' : `page ${at === 'intro' ? page + 1 : 1} of ${INTRO.length}`}. Permissions ${on} of ${PERMS.length}. ${state.group ? `Group “${state.group.name}” saved.` : 'No group yet.'}`;
}
go('start');
}
