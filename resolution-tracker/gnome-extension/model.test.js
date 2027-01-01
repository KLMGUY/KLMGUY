import assert from 'node:assert/strict';
import {test} from 'node:test';
import * as M from './model.js';

function perfect(state, date) {
    M.setValue(state, date, 'training', 1, 1);
    M.setValue(state, date, 'bible', 1, 1);
    M.setValue(state, date, 'sleep', 8, 1);
}

test('sleep only counts from 8 hours', () => {
    const s = M.emptyState();
    M.setValue(s, '2027-01-01', 'sleep', 7.5, 1);
    assert.equal(M.isDone(s, '2027-01-01', 'sleep'), false);
    M.setValue(s, '2027-01-01', 'sleep', 8, 2);
    assert.equal(M.isDone(s, '2027-01-01', 'sleep'), true);
});

test('streak crosses years, survives an unfinished today, breaks on a gap', () => {
    const s = M.emptyState();
    ['2026-12-29', '2026-12-31', '2027-01-01'].forEach(d => perfect(s, d));
    assert.equal(M.streak(s, '2027-01-01'), 2);
    assert.equal(M.streak(s, '2027-01-02'), 2);
    assert.equal(M.streak(s, '2027-01-03'), 0);
    assert.equal(M.perfectDays(s, '2026'), 2);
});

test('sleep steps', () => {
    assert.equal(M.stepSleep(null, -0.5), 8);
    assert.equal(M.stepSleep(8, 0.5), 8.5);
    assert.equal(M.stepSleep(0, -0.5), 0);
    assert.equal(M.stepSleep(24, 0.5), 24);
});

test('an edit made during a sync is kept and stays pending', () => {
    const s = M.emptyState();
    M.setValue(s, '2027-01-01', 'training', 1, 10);
    M.setValue(s, '2027-01-01', 'bible', 1, 10);
    const sent = M.pendingChanges(s);
    M.setValue(s, '2027-01-01', 'training', 0, 10);
    const next = M.applyServer(s, sent, [...sent,
        {date: '2027-01-01', habit: 'sleep', value: 9, updated_at: 5}]);
    assert.deepEqual(next.pending, ['2027-01-01|training']);
    assert.equal(M.getValue(next, '2027-01-01', 'training'), 0);
    assert.equal(M.getValue(next, '2027-01-01', 'bible'), 1);
    assert.equal(M.getValue(next, '2027-01-01', 'sleep'), 9);
});
