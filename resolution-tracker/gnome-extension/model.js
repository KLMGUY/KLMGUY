// Tracker logic without any GNOME imports, so it can be tested with Node.
// The Android app mirrors this in Model.kt; keep the two in step.

export const HABITS = [
    {id: 'training', name: 'Training'},
    {id: 'bible', name: 'Bible reading'},
    {id: 'sleep', name: 'Sleep'},
];
export const SLEEP_GOAL = 8;

export function dateKey(date) {
    const pad = n => String(n).padStart(2, '0');
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

export function addDays(key, days) {
    const date = new Date(`${key}T00:00:00Z`);
    date.setUTCDate(date.getUTCDate() + days);
    return date.toISOString().slice(0, 10);
}

/** State: {entries: {"date|habit": {value, updated_at}}, pending: ["date|habit"]} */
export function emptyState() {
    return {entries: {}, pending: []};
}

export function getValue(state, date, habit) {
    return state.entries[`${date}|${habit}`]?.value ?? null;
}

export function setValue(state, date, habit, value, now) {
    const key = `${date}|${habit}`;
    // Always move forward, even if another device's clock is ahead of ours.
    const previous = state.entries[key]?.updated_at ?? 0;
    state.entries[key] = {value, updated_at: Math.max(now, previous + 1)};
    if (!state.pending.includes(key))
        state.pending.push(key);
}

export function isDone(state, date, habit) {
    const value = getValue(state, date, habit);
    return value !== null && value >= (habit === 'sleep' ? SLEEP_GOAL : 1);
}

export function doneCount(state, date) {
    return HABITS.filter(h => isDone(state, date, h.id)).length;
}

export function isPerfect(state, date) {
    return doneCount(state, date) === HABITS.length;
}

/** Consecutive perfect days. An unfinished today does not break the streak. */
export function streak(state, today) {
    let day = isPerfect(state, today) ? today : addDays(today, -1);
    let count = 0;
    while (isPerfect(state, day)) {
        count++;
        day = addDays(day, -1);
    }
    return count;
}

export function perfectDays(state, year) {
    const days = new Set(Object.keys(state.entries).map(key => key.split('|')[0]));
    return [...days].filter(d => d.startsWith(`${year}-`) && isPerfect(state, d)).length;
}

/** The tracker starts in 2027, so show that year even on the last days of 2026. */
export function calendarYear(day) {
    return Math.max(2027, Number(day.slice(0, 4)));
}

/**
 * Lay out a year as small month grids. Positions are in units of one day cell.
 * weekStart is 0 for Sunday, 1 for Monday and so on.
 */
export function calendar(year, weekStart, columns) {
    const months = [];
    const days = [];
    for (let month = 0; month < 12; month++) {
        const x = (month % columns) * 8;
        const y = Math.floor(month / columns) * 8;
        months.push({month, x, y});
        const offset = (new Date(Date.UTC(year, month, 1)).getUTCDay() - weekStart + 7) % 7;
        const length = new Date(Date.UTC(year, month + 1, 0)).getUTCDate();
        for (let i = 0; i < length; i++) {
            days.push({
                date: new Date(Date.UTC(year, month, i + 1)).toISOString().slice(0, 10),
                x: x + (offset + i) % 7,
                y: y + 1.5 + Math.floor((offset + i) / 7),
            });
        }
    }
    return {months, days, width: columns * 8 - 1, height: Math.ceil(12 / columns) * 8 - 0.5};
}

/** The day at a position in cell units, or null. */
export function dayAt(layout, x, y) {
    return layout.days.find(
        d => x >= d.x && x < d.x + 1 && y >= d.y && y < d.y + 1)?.date ?? null;
}

/** The first tap logs the goal; later taps move in half hours. */
export function stepSleep(value, delta) {
    return value === null ? SLEEP_GOAL : Math.min(24, Math.max(0, value + delta));
}

export function pendingChanges(state) {
    return state.pending.map(key => {
        const [date, habit] = key.split('|');
        return {date, habit, ...state.entries[key]};
    });
}

/** Take the server's state, but keep edits made while the request was running. */
export function applyServer(state, sent, serverEntries) {
    const acknowledged = new Map(sent.map(c => [`${c.date}|${c.habit}`, c.updated_at]));
    const entries = {};
    for (const {date, habit, value, updated_at} of serverEntries)
        entries[`${date}|${habit}`] = {value, updated_at};
    const pending = state.pending.filter(
        key => acknowledged.get(key) !== state.entries[key].updated_at);
    for (const key of pending)
        entries[key] = state.entries[key];
    return {entries, pending};
}
