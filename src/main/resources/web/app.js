// Elevator Control Simulation – web interface.
// The simulation itself runs in Java; this script only sends actions to the JSON API
// and draws the state it gets back.
(() => {
  'use strict';

  const ROW_H = 64;                       // must match --row-h in style.css
  const SPEEDS = [1, 2, 4, 8];            // ticks per second
  const VIEWS = ['simulation', 'compare', 'patterns'];
  const ARROW = { UP: '↑', DOWN: '↓', NONE: '' };
  const STATES = ['IDLE', 'MOVING_UP', 'MOVING_DOWN', 'DOORS_OPEN', 'EMERGENCY'];
  const STATE_LABEL = {
    IDLE: 'Idle', MOVING_UP: 'Moving up', MOVING_DOWN: 'Moving down',
    DOORS_OPEN: 'Doors open', EMERGENCY: 'Emergency',
  };
  const STATE_TONE = {
    IDLE: 'idle', MOVING_UP: 'moving', MOVING_DOWN: 'moving', DOORS_OPEN: 'open', EMERGENCY: 'emergency',
  };
  const NORMAL_EVENTS = new Set([
    'STATE_CHANGED', 'PASSENGER_BOARDED', 'PASSENGER_ALIGHTED', 'PASSENGER_EVACUATED',
    'HALL_CALL_ASSIGNED', 'HALL_CALL_CANCELLED',
  ]);

  const $ = (selector, root = document) => root.querySelector(selector);
  const $$ = (selector, root = document) => Array.from(root.querySelectorAll(selector));
  const ui = {
    tick: $('#tick'), runState: $('#run-state'), tabs: $$('.tab'), views: $$('.view'),
    play: $('#play'), playIcon: $('#play-icon'), playLabel: $('#play-label'), step: $('#step'),
    speed: $('#speed'), strategy: $('#strategy'), strategyDescription: $('#strategy-description'),
    fire: $('#fire'), fireLabel: $('#fire-label'), fireBanner: $('#fire-banner'), fireClear: $('#fire-clear'),
    reset: $('#reset'), settingsToggle: $('#settings-toggle'), settings: $('#settings'),
    cfgFloors: $('#cfg-floors'), cfgElevators: $('#cfg-elevators'), cfgCapacity: $('#cfg-capacity'), cfgApply: $('#cfg-apply'),
    kpis: $('#kpis'), building: $('#building'), buildingMeta: $('#building-meta'),
    cars: $('#cars'), events: $('#events'), verbose: $('#verbose'),
    callMode: $('#call-mode'), callForm: $('#call-form'), callFrom: $('#call-from'), callTo: $('#call-to'),
    callSubmit: $('#call-submit'), swap: $('#swap'), trafficForm: $('#traffic-form'),
    compareForm: $('#compare-form'), compareResult: $('#compare-result'), compareButton: $('#cmp-run'),
    compareBuilding: $('#cmp-building'), patterns: $('#pattern-cards'),
    picker: $('#picker'), toast: $('#toast'),
  };

  let state = null;
  let layoutKey = '';
  let playing = false;
  let playTimer = null;
  let speed = 2;
  let lastSeenSeq = 0;
  let toastTimer = null;
  let compareLoaded = false;
  let compareBusy = false;
  let currentView = '';
  let lastTick = 0;

  // ------------------------------------------------------------------ API

  async function api(method, path, params) {
    let url = path;
    const init = { method };
    if (params) {
      const query = new URLSearchParams(params);
      if (method === 'GET') url += '?' + query; else init.body = query;
    }
    const response = await fetch(url, init);
    let data;
    try { data = await response.json(); } catch { data = { error: `Unexpected answer from the server (${response.status})` }; }
    if (!response.ok) throw new Error(data.error || `HTTP ${response.status}`);
    return data;
  }

  async function act(path, params, { quiet = false, tone = '' } = {}) {
    try {
      const data = await api('POST', path, params);
      apply(data.state);
      if (data.message && !quiet) toast(data.message, tone);
      return data;
    } catch (error) {
      toast(error.message, 'error');
      if (playing) setPlaying(false);
      return null;
    }
  }

  // ------------------------------------------------------------------ helpers

  const esc = (value) => String(value ?? '').replace(/[&<>"']/g,
    (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const fixed = (value, digits) => Number(value).toFixed(digits);
  const plural = (n, word) => `${n} ${word}${n === 1 ? '' : 's'}`;
  const icon = (name, cls = 'icon') => `<svg class="${cls}" aria-hidden="true"><use href="#i-${name}"/></svg>`;
  const checked = (group) => $('[aria-checked="true"]', group)?.dataset.value;

  /** Floor display text from the Java FloorDisplay ("4^", "HEREv", "0-", "FIRE") to a label. */
  function indicator(text) {
    if (text === 'FIRE') return { cls: 'fire', label: 'fire' };
    const symbol = text.slice(-1);
    const body = text.slice(0, -1);
    const arrow = symbol === '^' ? '↑' : symbol === 'v' ? '↓' : '';
    if (body === 'HERE') return { cls: 'here', label: arrow ? `here ${arrow}` : 'here' };
    return { cls: '', label: `${body}${arrow}` };
  }

  function toast(message, tone = '') {
    ui.toast.textContent = message;
    ui.toast.className = `toast show ${tone}`;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => { ui.toast.className = 'toast'; }, 3800);
  }

  function selectRadio(group, button) {
    $$('[role="radio"]', group).forEach((b) => b.setAttribute('aria-checked', String(b === button)));
  }

  // ------------------------------------------------------------------ views

  function showView(name) {
    const view = VIEWS.includes(name) ? name : 'simulation';
    if (currentView && view !== currentView) window.scrollTo(0, 0);
    currentView = view;
    ui.views.forEach((section) => { section.hidden = section.dataset.view !== view; });
    ui.tabs.forEach((tab) => {
      if (tab.dataset.view === view) tab.setAttribute('aria-current', 'page');
      else tab.removeAttribute('aria-current');
    });
    closePicker();
    closeSettings();
    if (view === 'compare' && !compareLoaded) runCompare();
  }

  function spotlight(key) {
    const targets = $$(`[data-spot~="${key}"]`);
    if (location.hash !== '#simulation') history.pushState(null, '', '#simulation');
    showView('simulation');
    requestAnimationFrame(() => {
      if (targets[0]) targets[0].scrollIntoView({ behavior: 'smooth', block: 'center' });
      targets.forEach((target) => {
        target.style.setProperty('--spot', `var(--${key})`);
        target.classList.remove('spotlight');
        void target.offsetWidth;            // restart the animation
        target.classList.add('spotlight');
      });
    });
  }

  // ------------------------------------------------------------------ play loop

  const tickInterval = () => 1000 / speed;

  function setSpeed(value) {
    speed = SPEEDS.includes(value) ? value : 2;
    $$('button', ui.speed).forEach((b) => b.setAttribute('aria-checked', String(Number(b.dataset.speed) === speed)));
    document.documentElement.style.setProperty('--tick-ms', `${Math.round(tickInterval() * 0.92)}ms`);
  }

  function setPlaying(on) {
    playing = on;
    ui.playLabel.textContent = on ? 'Pause' : 'Play';
    ui.playIcon.setAttribute('href', on ? '#i-pause' : '#i-play');
    clearTimeout(playTimer);
    if (state) renderStatus();
    if (on) loop();
  }

  async function loop() {
    if (!playing) return;
    const started = performance.now();
    await act('/api/step', { ticks: 1 }, { quiet: true });
    if (!playing) return;
    playTimer = setTimeout(loop, Math.max(0, tickInterval() - (performance.now() - started)));
  }

  // ------------------------------------------------------------------ rendering

  function apply(next) {
    state = next;
    const { floors, elevators, capacity } = state.config;
    const key = `${floors}x${elevators}x${capacity}`;
    if (key !== layoutKey) {
      layoutKey = key;
      lastSeenSeq = 0;
      buildBuilding();
      buildFloorSelects();
      syncSettings();
    }
    const newest = state.events.length ? state.events[state.events.length - 1].seq : 0;
    if (newest < lastSeenSeq) lastSeenSeq = 0;   // the building was reset
    if (state.tick < lastTick) freezeAnimations();   // reset: cars jump back instead of sliding
    lastTick = state.tick;
    renderHeader();
    renderKpis();
    renderBuilding();
    renderCars();
    renderEvents();
    renderLive();
    lastSeenSeq = newest;
  }

  function renderStatus() {
    const [tone, label] = state.fireAlarm ? ['fire', 'Fire alarm']
      : playing ? ['running', 'Running']
        : state.idle ? ['idle', 'Idle'] : ['paused', 'Paused'];
    ui.runState.dataset.tone = tone;
    ui.runState.lastElementChild.textContent = label;
  }

  function renderHeader() {
    ui.tick.textContent = state.tick;
    renderStatus();

    if (ui.strategy.children.length !== state.strategies.length) {
      ui.strategy.innerHTML = state.strategies.map((s) =>
        `<button type="button" role="radio" class="mono" data-strategy="${esc(s.name)}">${esc(s.name)}</button>`).join('');
    }
    $$('button', ui.strategy).forEach((b) => b.setAttribute('aria-checked', String(b.dataset.strategy === state.strategy)));
    const current = state.strategies.find((s) => s.name === state.strategy);
    ui.strategyDescription.innerHTML = current ? `<b>${esc(current.name)}</b> &nbsp;${esc(current.description)}` : '';

    ui.fire.classList.toggle('active', state.fireAlarm);
    ui.fireLabel.textContent = state.fireAlarm ? 'Clear alarm' : 'Fire alarm';
    ui.fireBanner.hidden = !state.fireAlarm;
    ui.callSubmit.disabled = state.fireAlarm;
    $('button[type="submit"]', ui.trafficForm).disabled = state.fireAlarm;

    const { floors, elevators, capacity } = state.config;
    ui.buildingMeta.textContent = `${floors} floors · ${plural(elevators, 'car')} · ${capacity} per car`;
    ui.compareBuilding.textContent = `Uses the current building: ${floors} floors, ${plural(elevators, 'car')}, ${capacity} per car.`;
  }

  function renderKpis() {
    const s = state.stats;
    const c = state.counts;
    const lost = [];
    if (c.evacuated) lost.push(`${c.evacuated} evacuated`);
    if (c.cancelled + c.rejected) lost.push(`${c.cancelled + c.rejected} cancelled`);
    const tile = (label, value, sub, unit = '', warn = false) =>
      `<div class="kpi"><span class="kpi-label">${label}</span>
        <span class="kpi-value">${value}${unit ? `<small>${unit}</small>` : ''}</span>
        <span class="kpi-sub${warn ? ' warn' : ''}">${sub}</span></div>`;
    ui.kpis.innerHTML =
      tile('Waiting', c.waiting, 'on the floors')
      + tile('Riding', c.riding, 'inside the cars')
      + tile('Delivered', c.delivered, lost.length ? lost.join(' · ') : 'reached their floor', '', lost.length > 0)
      + tile('Upcoming', c.scheduled, 'random traffic')
      + tile('Avg wait', fixed(s.averageWait, 1), 'call → boarding', 'ticks')
      + tile('Max wait', s.maxWait, 'longest so far', 'ticks')
      + tile('Avg journey', fixed(s.averageJourney, 1), 'call → arrival', 'ticks')
      + tile('Floors travelled', s.floorsTravelled, 'all cars together');
  }

  function buildBuilding() {
    const { floors } = state.config;
    ui.building.style.setProperty('--cars', state.cars.length);

    const head = `<div class="b-head">
        <span>Floor</span><span>Call</span><span>Waiting</span>
        <span class="b-head-shafts">${state.cars.map((c) => `<span>${esc(c.id)}</span>`).join('')}</span>
        <span class="b-head-display"><i class="pdot observer"></i>Floor display</span>
      </div>`;

    let rows = '';
    for (let floor = floors - 1; floor >= 0; floor--) {
      const up = floor < floors - 1 ? hallButton(floor, 'UP') : '<span class="hall-gap"></span>';
      const down = floor > 0 ? hallButton(floor, 'DOWN') : '<span class="hall-gap"></span>';
      rows += `<div class="b-row" data-floor="${floor}">
          <div class="b-floor"><span>${floor}</span>${floor === 0 ? '<small>Lobby</small>' : ''}</div>
          <div class="b-hall">${up}${down}</div>
          <div class="b-wait"></div>
          <div class="b-shaft-space"></div>
          <div class="b-display"></div>
        </div>`;
    }

    const shafts = state.cars.map((car, index) => `
        <div class="shaft" style="--i:${index}">
          <div class="car" data-car="${esc(car.id)}" data-state="IDLE">
            <div class="car-head"><span class="car-id">${esc(car.id)}</span><span class="car-dir"></span><span class="car-load">0/${car.capacity}</span></div>
            <div class="cabin"><div class="pax"></div><i class="door l"></i><i class="door r"></i></div>
          </div>
        </div>`).join('');

    ui.building.innerHTML = `${head}<div class="b-body"><div class="b-rows">${rows}</div><div class="b-cars">${shafts}</div></div>`;
    freezeAnimations();
  }

  function freezeAnimations() {
    ui.building.classList.add('no-anim');
    requestAnimationFrame(() => requestAnimationFrame(() => ui.building.classList.remove('no-anim')));
  }

  function hallButton(floor, direction) {
    const word = direction === 'UP' ? 'up' : 'down';
    return `<button type="button" class="hall" data-floor="${floor}" data-dir="${direction}"
              aria-label="Floor ${floor}: call a car going ${word}">${icon(word)}<span class="assigned"></span></button>`;
  }

  function waiting(count, direction) {
    if (!count) return '';
    const word = direction === 'UP' ? 'up' : 'down';
    return `<span class="wait" title="${plural(count, 'person')} waiting to go ${word}">${icon('person')}${count}<span class="wait-dir">${ARROW[direction]}</span></span>`;
  }

  function renderBuilding() {
    const rows = new Map();
    $$('.b-row', ui.building).forEach((row) => rows.set(Number(row.dataset.floor), row));

    for (const floor of state.floors) {
      const row = rows.get(floor.floor);
      if (!row) continue;
      for (const [direction, info] of [['UP', floor.up], ['DOWN', floor.down]]) {
        const button = $(`.hall[data-dir="${direction}"]`, row);
        if (!button) continue;
        const badge = $('.assigned', button);
        button.classList.toggle('lit', info.lit);
        button.disabled = state.fireAlarm;
        badge.textContent = info.lit ? (info.assigned || '…') : '';
        badge.classList.toggle('pending', info.lit && !info.assigned);
        button.title = info.lit
          ? (info.assigned ? `Car ${info.assigned} is on its way` : 'Waiting for a free car')
          : `Call a car going ${direction === 'UP' ? 'up' : 'down'}`;
      }
      $('.b-wait', row).innerHTML = waiting(floor.up.waiting, 'UP') + waiting(floor.down.waiting, 'DOWN');
      $('.b-display', row).innerHTML = floor.display.map((d) => {
        const shown = indicator(d.text);
        return `<span class="ind ${shown.cls}"><b>${esc(d.car)}</b>${esc(shown.label)}</span>`;
      }).join('');
    }

    const topFloor = state.config.floors - 1;
    for (const car of state.cars) {
      const node = $(`.car[data-car="${CSS.escape(car.id)}"]`, ui.building);
      if (!node) continue;
      node.dataset.state = car.state;
      node.classList.toggle('evacuated', car.state === 'EMERGENCY' && car.floor === 0 && car.direction === 'NONE');
      node.style.transform = `translateY(${(topFloor - car.floor) * ROW_H}px)`;
      $('.car-dir', node).textContent = ARROW[car.direction] || '';
      $('.car-load', node).textContent = `${car.load}/${car.capacity}`;
      $('.pax', node).innerHTML = '<i></i>'.repeat(Math.min(car.load, 12));
      node.title = `Car ${car.id}: ${STATE_LABEL[car.state] || car.state}, floor ${car.floor}, ${car.load}/${car.capacity} passengers`;
    }
  }

  function renderCars() {
    ui.cars.innerHTML = state.cars.map((car) => {
      const percent = Math.round((100 * car.load) / car.capacity);
      const stops = car.cabinStops.length
        ? car.cabinStops.map((f) => `<span class="chip">${f}</span>`).join('')
        : '<span class="none">–</span>';
      const calls = car.hallCalls.length
        ? car.hallCalls.map((c) => `<span class="chip chip-call">${c.floor}${ARROW[c.direction]}</span>`).join('')
        : '<span class="none">–</span>';
      return `<div class="car-row" data-tone="${STATE_TONE[car.state] || 'idle'}">
          <div class="car-badge">${esc(car.id)}</div>
          <div class="car-main">
            <div class="car-line"><span class="car-name">Car ${esc(car.id)}</span><span class="state-pill">${esc(STATE_LABEL[car.state] || car.state)}</span></div>
            <div class="car-line"><span class="lbl">Stops</span>${stops}<span class="lbl sep">Calls</span>${calls}</div>
          </div>
          <div class="car-aside">
            <div class="car-floor" title="Current floor"><span class="num">${car.floor}</span><span class="dir">${ARROW[car.direction] || ''}</span></div>
            <div class="load" title="${car.load} of ${car.capacity} places taken">
              <span class="load-bar${car.load >= car.capacity ? ' full' : ''}"><span style="width:${percent}%"></span></span>${car.load}/${car.capacity}
            </div>
          </div>
        </div>`;
    }).join('');
  }

  function eventClass(type) {
    switch (type) {
      case 'PASSENGER_BOARDED': return 'board';
      case 'PASSENGER_ALIGHTED': return 'alight';
      case 'PASSENGER_EVACUATED': return 'evac';
      case 'HALL_CALL_ASSIGNED':
      case 'HALL_CALL_CANCELLED': return 'mediator';
      case 'STATE_CHANGED': return 'state';
      default: return 'other';
    }
  }

  function renderEvents() {
    const verbose = ui.verbose.checked;
    const shown = state.events.filter((e) => verbose || NORMAL_EVENTS.has(e.type)).slice(-100).reverse();
    ui.events.innerHTML = shown.length
      ? shown.map((e) => `<li class="ev ${eventClass(e.type)}${e.seq > lastSeenSeq ? ' new' : ''}">
            <span class="ev-t">${String(e.tick).padStart(3, '0')}</span>
            <span class="ev-car">${esc(e.car)}</span>
            <span class="ev-text"><i class="ev-dot"></i><span>${esc(e.detail)}</span></span></li>`).join('')
      : '<li class="empty">Nothing has happened yet. Call a car to start.</li>';
  }

  function buildFloorSelects() {
    const options = Array.from({ length: state.config.floors }, (_, f) =>
      `<option value="${f}">${f === 0 ? '0 · Lobby' : `Floor ${f}`}</option>`).join('');
    ui.callFrom.innerHTML = options;
    ui.callTo.innerHTML = options;
    ui.callFrom.value = '0';
    ui.callTo.value = String(state.config.floors - 1);
  }

  function syncSettings() {
    ui.cfgFloors.value = state.config.floors;
    ui.cfgElevators.value = state.config.elevators;
    ui.cfgCapacity.value = state.config.capacity;
    ui.cfgFloors.max = state.limits.floors;
    ui.cfgElevators.max = state.limits.elevators;
    ui.cfgCapacity.max = state.limits.capacity;
  }

  // ------------------------------------------------------------------ destination picker

  function openPicker(button) {
    const floor = Number(button.dataset.floor);
    const direction = button.dataset.dir;
    const targets = [];
    if (direction === 'UP') for (let f = floor + 1; f < state.config.floors; f++) targets.push(f);
    else for (let f = floor - 1; f >= 0; f--) targets.push(f);

    ui.picker.innerHTML = `<div class="picker-head" id="picker-title">Floor ${floor} ${ARROW[direction]} <span>· where to?</span></div>
      <div class="picker-grid">${targets.map((f) => `<button type="button" data-to="${f}">${f}</button>`).join('')}</div>`;
    ui.picker.dataset.from = String(floor);
    ui.picker.hidden = false;

    const rect = button.getBoundingClientRect();
    const width = ui.picker.offsetWidth;
    const height = ui.picker.offsetHeight;
    const viewportW = document.documentElement.clientWidth;
    const left = Math.min(rect.right + 12, viewportW - width - 12);
    const top = Math.min(rect.top - 10, window.innerHeight - height - 12);
    ui.picker.style.left = `${window.scrollX + Math.max(12, left)}px`;
    ui.picker.style.top = `${window.scrollY + Math.max(72, top)}px`;
    $('button', ui.picker)?.focus();
  }

  function closePicker() { ui.picker.hidden = true; }

  function closeSettings() {
    ui.settings.hidden = true;
    ui.settingsToggle.setAttribute('aria-expanded', 'false');
  }

  // ------------------------------------------------------------------ compare

  async function runCompare(event) {
    if (event) event.preventDefault();
    if (compareBusy) return;
    compareBusy = true;
    ui.compareButton.disabled = true;
    ui.compareButton.textContent = 'Running…';
    if (compareLoaded) ui.compareResult.classList.add('is-loading');
    else ui.compareResult.innerHTML = skeleton();
    try {
      const data = await api('GET', '/api/compare', {
        pattern: checked($('#cmp-pattern')) || 'evening', count: $('#cmp-count').value || '40',
        seed: $('#cmp-seed').value || '1', runs: $('#cmp-runs').value || '1',
      });
      ui.compareResult.innerHTML = compareHtml(data);
      compareLoaded = true;
    } catch (error) {
      toast(error.message, 'error');
      if (!compareLoaded) ui.compareResult.innerHTML = '';
    } finally {
      compareBusy = false;
      ui.compareResult.classList.remove('is-loading');
      ui.compareButton.disabled = false;
      ui.compareButton.textContent = 'Run comparison';
    }
  }

  function skeleton() {
    return `<div class="skeleton sk-finding"></div>
      <div class="sk-cards"><div class="skeleton"></div><div class="skeleton"></div><div class="skeleton"></div></div>
      <div class="skeleton sk-chart"></div>`;
  }

  function compareHtml(data) {
    const results = data.results;
    const find = (name) => results.find((r) => r.strategy === name);
    const minOf = (key) => Math.min(...results.map((r) => r[key]));
    const describe = (name) => (state?.strategies.find((s) => s.name === name) || {}).description || '';
    const name = (n) => `<span class="name">${esc(n)}</span>`;

    const fastest = find(data.bestWait);
    const slowest = results.reduce((a, b) => (b.averageWait > a.averageWait ? b : a));
    const thrifty = find(data.leastTravel);
    const saving = slowest.averageWait > 0 ? Math.round(100 * (1 - fastest.averageWait / slowest.averageWait)) : 0;

    let headline = `${name(fastest.strategy)} gives the shortest average wait: ${fixed(fastest.averageWait, 1)} ticks`;
    headline += slowest !== fastest && saving > 0 ? `, ${saving}% less than ${name(slowest.strategy)}.` : '.';
    const tradeOff = thrifty !== fastest
      ? `${name(thrifty.strategy)} travels the fewest floors (${fixed(thrifty.floorsTravelled, 0)} against ${fixed(fastest.floorsTravelled, 0)}), so choosing a strategy is a trade-off between waiting time and energy.`
      : 'It also travels the fewest floors, so here it wins on both waiting time and energy.';

    const badges = (r) => [
      r.strategy === data.bestWait ? 'Shortest wait' : '',
      r.strategy === data.bestJourney ? 'Shortest journey' : '',
      r.strategy === data.leastTravel ? 'Least travel' : '',
    ].filter(Boolean).map((b) => `<span class="badge">${icon('check')}${b}</span>`).join('');

    const metric = (label, value, win) => `<div><dt>${label}</dt><dd class="${win ? 'win' : ''}">${value}</dd></div>`;
    const cards = results.map((r) => `<article class="card s-card${r.strategy === data.bestWait ? ' is-best' : ''}">
        <header><span class="s-name">${esc(r.strategy)}</span><span class="badges">${badges(r)}</span></header>
        <p class="s-desc">${esc(describe(r.strategy))}</p>
        <dl class="s-metrics">
          ${metric('Average wait', `${fixed(r.averageWait, 1)} ticks`, r.strategy === data.bestWait)}
          ${metric('Average journey', `${fixed(r.averageJourney, 1)} ticks`, r.strategy === data.bestJourney)}
          ${metric('Floors travelled', fixed(r.floorsTravelled, 0), r.strategy === data.leastTravel)}
        </dl>
      </article>`).join('');

    const chart = (title, subtitle, key, best, digits) => {
      const max = Math.max(...results.map((r) => r[key]), 0.001);
      return `<section class="card chart"><h3>${title}</h3><p>${subtitle}</p>${results.map((r) => `
          <div class="bar-row${r.strategy === best ? ' best' : ''}">
            <span class="bar-name">${esc(r.strategy)}</span>
            <span class="bar-track"><span class="bar-fill" style="width:${((100 * r[key]) / max).toFixed(1)}%"></span></span>
            <span class="bar-value">${fixed(r[key], digits)}</span>
          </div>`).join('')}</section>`;
    };

    const columns = [
      ['averageWait', 'Avg wait', 2], ['maxWait', 'Max wait', 1], ['averageRide', 'Avg ride', 2],
      ['averageJourney', 'Avg journey', 2], ['floorsTravelled', 'Floors travelled', 1], ['ticks', 'Ticks to finish', 1],
    ];
    const best = Object.fromEntries(columns.map(([key]) => [key, minOf(key)]));
    const table = `<section class="card table-card"><div class="table-scroll"><table class="table">
        <thead><tr><th scope="col">Strategy</th>${columns.map(([, label]) => `<th scope="col">${label}</th>`).join('')}</tr></thead>
        <tbody>${results.map((r) => `<tr><th scope="row">${esc(r.strategy)}</th>${columns.map(([key, , digits]) =>
          `<td class="${r[key] === best[key] ? 'win' : ''}">${fixed(r[key], digits)}${key === 'ticks' && !r.finished ? ' *' : ''}</td>`).join('')}</tr>`).join('')}
        </tbody></table></div></section>`;

    return `<section class="card finding">
        <span class="finding-label"><i class="pdot strategy"></i>Result</span>
        <h2>${headline}</h2>
        <p>${tradeOff}</p>
        <p class="source">${esc(data.scenario)}. Averages per run; lower is better everywhere.</p>
      </section>
      <div class="s-cards">${cards}</div>
      <div class="charts">
        ${chart('Average wait', 'Ticks from pressing the button to boarding', 'averageWait', data.bestWait, 1)}
        ${chart('Floors travelled', 'All cars together, a stand-in for energy use', 'floorsTravelled', data.leastTravel, 0)}
      </div>
      ${table}`;
  }

  // ------------------------------------------------------------------ patterns

  const PATTERN_ICONS = {
    state: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><circle cx="6" cy="12" r="3"/><circle cx="18" cy="12" r="3"/><path d="M8.6 9.6C10.8 7.5 13.2 7.5 15.4 9.6M15.4 14.4c-2.2 2.1-4.6 2.1-6.8 0"/><path d="m13.6 8.6 1.9 1 .2-2.1M10.4 15.4l-1.9-1-.2 2.1"/></svg>',
    mediator: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round"><circle cx="12" cy="12" r="3.2"/><circle cx="4.5" cy="5" r="1.8"/><circle cx="19.5" cy="5" r="1.8"/><circle cx="4.5" cy="19" r="1.8"/><circle cx="19.5" cy="19" r="1.8"/><path d="m5.9 6.3 3.8 3.5M18.1 6.3l-3.8 3.5M5.9 17.7l3.8-3.5M18.1 17.7l-3.8-3.5"/></svg>',
    strategy: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M12 21v-7M12 14 6 6.5M12 14l6-7.5M12 14V4.5"/><circle cx="6" cy="5" r="1.7"/><circle cx="12" cy="3.5" r="1.7"/><circle cx="18" cy="5" r="1.7"/></svg>',
    observer: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round"><circle cx="12" cy="12" r="2.2"/><path d="M8.5 8.5a5 5 0 0 0 0 7M15.5 8.5a5 5 0 0 1 0 7M5.6 5.6a9 9 0 0 0 0 12.8M18.4 5.6a9 9 0 0 1 0 12.8"/></svg>',
  };

  const PATTERNS = [
    {
      key: 'state', name: 'State',
      problem: 'A car has to behave differently when it is idle, moving, stopped with its doors open, or recalled by a fire alarm.',
      how: '<code>Elevator</code> is the context. Every tick it calls <code>state.tick(this)</code>, and the current state object decides what the car does and which state comes next. Adding the fire mode needed one new class, not changes to a big switch.',
      classes: ['Elevator', 'ElevatorState', 'IdleState', 'MovingUpState', 'MovingDownState', 'DoorsOpenState', 'EmergencyState'],
      live: 'Cars in each state',
    },
    {
      key: 'mediator', name: 'Mediator',
      problem: 'Cars and the call panels on every floor have to work together, but they should not know about each other.',
      how: '<code>FloorPanel</code> and <code>Elevator</code> only talk to <code>ElevatorController</code>. It gives every hall call to exactly one car, calls off a second car that is no longer needed, sends another car when one is full, and runs the fire recall.',
      classes: ['ElevatorMediator', 'ElevatorController', 'FloorPanel', 'Elevator'],
      live: 'Open hall calls',
    },
    {
      key: 'strategy', name: 'Strategy',
      problem: 'Which car should answer a call? There is no single best answer: short waits and low energy pull in different directions.',
      how: 'The controller asks a <code>DispatchStrategy</code> to choose the car. Three algorithms implement it. They can be swapped while the simulation runs and compared on identical traffic.',
      classes: ['DispatchStrategy', 'NearestElevatorStrategy', 'LeastBusyStrategy', 'DirectionAwareStrategy'],
      live: 'Active strategy',
      extra: '<a class="btn btn-ghost btn-sm" href="#compare">Compare them</a>',
    },
    {
      key: 'observer', name: 'Observer',
      problem: 'Floor displays, statistics and logs must react to what the cars do, without the car code depending on any of them.',
      how: '<code>Elevator</code> is the subject. It pushes an immutable <code>ElevatorEvent</code> to every attached <code>ElevatorObserver</code>. The activity feed on this page is one more observer; adding it did not change <code>Elevator</code>.',
      classes: ['ElevatorEventSource', 'ElevatorObserver', 'ElevatorEvent', 'FloorDisplay', 'StatisticsCollector', 'WebEventFeed'],
      live: 'Latest events',
    },
  ];

  function buildPatterns() {
    ui.patterns.innerHTML = PATTERNS.map((p) => `<article class="card pattern" style="--c: var(--${p.key})">
        <header class="pattern-head">
          <span class="pattern-icon">${PATTERN_ICONS[p.key]}</span>
          <div><h2>${p.name}</h2><span class="pattern-kind">Behavioral pattern</span></div>
        </header>
        <div class="pattern-body">
          <p class="pattern-problem">${p.problem}</p>
          <p class="pattern-how">${p.how}</p>
          <div class="classes">${p.classes.map((c) => `<span class="code-chip">${c}</span>`).join('')}</div>
        </div>
        <div class="live"><div class="live-label"><i></i>Live · ${p.live}</div><div class="live-rows" data-live="${p.key}"></div></div>
        <footer class="pattern-foot">${p.extra || ''}
          <button type="button" class="btn btn-sm" data-spotlight="${p.key}">Show in simulation ${icon('arrow-right')}</button>
        </footer>
      </article>`).join('');
  }

  function renderLive() {
    const slot = (key) => $(`[data-live="${key}"]`, ui.patterns);

    const counts = Object.fromEntries(STATES.map((s) => [s, state.cars.filter((c) => c.state === s)]));
    slot('state').innerHTML = `<div class="state-chips">${STATES.map((s) => {
      const cars = counts[s];
      return `<span class="state-chip${cars.length ? '' : ' zero'}" data-tone="${STATE_TONE[s]}">${s}<b>${cars.map((c) => esc(c.id)).join(' ') || '0'}</b></span>`;
    }).join('')}</div>`;

    const calls = [];
    for (const floor of state.floors) {
      for (const [direction, info] of [['UP', floor.up], ['DOWN', floor.down]]) {
        if (info.lit) calls.push({ floor: floor.floor, direction, car: info.assigned, waiting: info.waiting });
      }
    }
    slot('mediator').innerHTML = calls.length
      ? calls.slice(0, 4).map((c) => `<div class="live-row">
          <span class="chip chip-call">${c.floor}${ARROW[c.direction]}</span>
          <span class="grow">${plural(c.waiting, 'person')} waiting</span>
          ${c.car ? `<span class="muted">sent</span><span class="car-badge sm" data-tone="${STATE_TONE[(state.cars.find((x) => x.id === c.car) || {}).state] || 'idle'}">${esc(c.car)}</span>` : '<span class="muted">no free car yet</span>'}
        </div>`).join('') + (calls.length > 4 ? `<div class="live-empty">and ${calls.length - 4} more</div>` : '')
      : '<p class="live-empty">No open hall calls. Press ↑ or ↓ on a floor in the simulation.</p>';

    slot('strategy').innerHTML = `<div class="options" role="radiogroup" aria-label="Dispatch strategy">${state.strategies.map((s) => `
        <button type="button" class="option" role="radio" aria-checked="${s.name === state.strategy}" data-strategy="${esc(s.name)}">
          <span class="radio"></span>
          <span><span class="option-name">${esc(s.name)}</span><span class="option-desc">${esc(s.description)}</span></span>
        </button>`).join('')}</div>`;

    const recent = state.events.filter((e) => NORMAL_EVENTS.has(e.type)).slice(-3).reverse();
    const total = state.events.length ? state.events[state.events.length - 1].seq : 0;
    slot('observer').innerHTML = (recent.length
      ? recent.map((e) => `<div class="live-row"><span class="ev-car">${esc(e.car)}</span><span class="grow">${esc(e.detail)}</span><span class="muted">t${e.tick}</span></div>`).join('')
      : '<p class="live-empty">No events yet.</p>')
      + `<p class="live-empty">${plural(total, 'event')} pushed to ${state.config.floors} floor displays, the statistics and this page.</p>`;
  }

  // ------------------------------------------------------------------ events

  ui.play.addEventListener('click', () => setPlaying(!playing));
  ui.step.addEventListener('click', () => act('/api/step', { ticks: 1 }, { quiet: true }));
  ui.speed.addEventListener('click', (event) => {
    const button = event.target.closest('button[data-speed]');
    if (!button) return;
    setSpeed(Number(button.dataset.speed));
  });

  document.addEventListener('click', (event) => {
    const choice = event.target.closest('[data-strategy]');
    if (choice && state && choice.dataset.strategy !== state.strategy) {
      act('/api/strategy', { name: choice.dataset.strategy });
    }
    const spot = event.target.closest('[data-spotlight]');
    if (spot) spotlight(spot.dataset.spotlight);
  });

  const toggleFire = () => act('/api/fire', { active: String(!state.fireAlarm) }, { tone: state.fireAlarm ? '' : 'error' });
  ui.fire.addEventListener('click', toggleFire);
  ui.fireClear.addEventListener('click', toggleFire);
  ui.reset.addEventListener('click', () => act('/api/reset', {}));

  ui.settingsToggle.addEventListener('click', (event) => {
    event.stopPropagation();
    const open = ui.settings.hidden;
    ui.settings.hidden = !open;
    ui.settingsToggle.setAttribute('aria-expanded', String(open));
    if (open) ui.cfgFloors.focus();
  });
  ui.cfgApply.addEventListener('click', async () => {
    const done = await act('/api/reset', {
      floors: ui.cfgFloors.value, elevators: ui.cfgElevators.value, capacity: ui.cfgCapacity.value,
    });
    if (done) { closeSettings(); compareLoaded = false; }
  });

  ui.callMode.addEventListener('click', (event) => {
    const tab = event.target.closest('[data-mode]');
    if (!tab) return;
    $$('[data-mode]', ui.callMode).forEach((b) => b.setAttribute('aria-selected', String(b === tab)));
    ui.callForm.hidden = tab.dataset.mode !== 'ride';
    ui.trafficForm.hidden = tab.dataset.mode !== 'traffic';
  });
  ui.callForm.addEventListener('submit', (event) => {
    event.preventDefault();
    act('/api/request', { from: ui.callFrom.value, to: ui.callTo.value });
  });
  ui.swap.addEventListener('click', () => {
    const from = ui.callFrom.value;
    ui.callFrom.value = ui.callTo.value;
    ui.callTo.value = from;
  });
  ui.trafficForm.addEventListener('submit', (event) => {
    event.preventDefault();
    const params = { count: $('#traffic-count').value, pattern: checked($('#traffic-pattern')) || 'mixed' };
    if ($('#traffic-seed').value !== '') params.seed = $('#traffic-seed').value;
    act('/api/random', params);
  });
  $$('#traffic-pattern, #cmp-pattern').forEach((group) => group.addEventListener('click', (event) => {
    const button = event.target.closest('[role="radio"]');
    if (button) selectRadio(group, button);
  }));
  ui.compareForm.addEventListener('submit', runCompare);
  ui.verbose.addEventListener('change', () => state && renderEvents());

  ui.building.addEventListener('click', (event) => {
    const button = event.target.closest('.hall');
    if (!button || button.disabled) return;
    event.stopPropagation();
    openPicker(button);
  });
  ui.picker.addEventListener('click', (event) => {
    const target = event.target.closest('button[data-to]');
    if (!target) return;
    closePicker();
    act('/api/request', { from: ui.picker.dataset.from, to: target.dataset.to });
  });
  document.addEventListener('click', (event) => {
    if (!ui.picker.hidden && !ui.picker.contains(event.target)) closePicker();
    if (!ui.settings.hidden && !ui.settings.contains(event.target) && event.target !== ui.settingsToggle) closeSettings();
  });

  document.addEventListener('keydown', (event) => {
    if (event.key === 'Escape') { closePicker(); closeSettings(); return; }
    const tag = (event.target.tagName || '').toLowerCase();
    if (['input', 'select', 'textarea'].includes(tag)) return;
    if (event.key === ' ' && tag !== 'button') { event.preventDefault(); setPlaying(!playing); }
    if (event.key === 'ArrowRight') { event.preventDefault(); act('/api/step', { ticks: 1 }, { quiet: true }); }
  });

  window.addEventListener('hashchange', () => showView(location.hash.slice(1)));

  // ------------------------------------------------------------------ start

  document.documentElement.style.setProperty('--row-h', `${ROW_H}px`);
  setSpeed(2);
  buildPatterns();
  api('GET', '/api/state')
    .then(apply)
    .catch((error) => toast(`Cannot reach the simulation server: ${error.message}`, 'error'))
    .finally(() => showView(location.hash.slice(1)));   // the compare view needs the strategy descriptions
})();
