import Atk from 'gi://Atk';
import Clutter from 'gi://Clutter';
import Gio from 'gi://Gio';
import GLib from 'gi://GLib';
import GObject from 'gi://GObject';
import Shell from 'gi://Shell';
import Soup from 'gi://Soup';
import St from 'gi://St';

import {Extension} from 'resource:///org/gnome/shell/extensions/extension.js';
import * as Main from 'resource:///org/gnome/shell/ui/main.js';
import * as PanelMenu from 'resource:///org/gnome/shell/ui/panelMenu.js';
import * as PopupMenu from 'resource:///org/gnome/shell/ui/popupMenu.js';

import * as Model from './model.js';

const SYNC_INTERVAL_SECONDS = 300;

Gio._promisify(Soup.Session.prototype, 'send_and_read_async', 'send_and_read_finish');

/** Holds the local copy of the data and syncs it with the server. */
class Tracker {
    constructor(settings, onChange) {
        this._settings = settings;
        this._onChange = onChange;
        this._session = new Soup.Session({timeout: 10});
        this._cancellable = new Gio.Cancellable();
        this._dir = GLib.build_filenamev([GLib.get_user_data_dir(), 'resolution-tracker']);
        this._file = GLib.build_filenamev([this._dir, 'state.json']);
        this.state = this._load();
        this.status = '';
    }

    _load() {
        try {
            const [, bytes] = GLib.file_get_contents(this._file);
            const state = JSON.parse(new TextDecoder().decode(bytes));
            if (state.entries && Array.isArray(state.pending))
                return state;
        } catch (error) {
            if (!error.matches?.(GLib.FileError, GLib.FileError.NOENT))
                console.warn(`Resolution Tracker: could not read saved data: ${error.message}`);
        }
        return Model.emptyState();
    }

    _save() {
        try {
            GLib.mkdir_with_parents(this._dir, 0o700);
            GLib.file_set_contents(this._file, JSON.stringify(this.state));
        } catch (error) {
            console.warn(`Resolution Tracker: could not save data: ${error.message}`);
        }
    }

    set(date, habit, value) {
        Model.setValue(this.state, date, habit, value, Date.now());
        this._save();
        this._onChange();
        this.sync();
    }

    async sync() {
        if (this._syncing) {
            this._syncAgain = true;
            return;
        }
        this._syncing = true;
        try {
            do {
                this._syncAgain = false;
                await this._syncOnce();
            } while (this._syncAgain && !this._cancellable.is_cancelled());
        } catch (error) {
            this.status = error.message;
        } finally {
            this._syncing = false;
        }
        if (!this._cancellable.is_cancelled())
            this._onChange();
    }

    async _syncOnce() {
        const token = this._settings.get_string('token').trim();
        const url = this._settings.get_string('server-url').trim().replace(/\/+$/, '');
        if (!token || !url)
            throw new Error('Sync is not set up yet');

        const sent = Model.pendingChanges(this.state);
        let message;
        try {
            message = Soup.Message.new('POST', `${url}/api/sync`);
        } catch {
            message = null;
        }
        if (!message)
            throw new Error('The server address is not valid');
        message.request_headers.append('Authorization', `Bearer ${token}`);
        message.set_request_body_from_bytes('application/json',
            new GLib.Bytes(new TextEncoder().encode(JSON.stringify({changes: sent}))));

        let bytes;
        try {
            bytes = await this._session.send_and_read_async(
                message, GLib.PRIORITY_DEFAULT, this._cancellable);
        } catch {
            throw new Error('Offline: changes are saved here');
        }
        if (message.status_code === 401)
            throw new Error('The server rejected the token');
        if (message.status_code !== 200)
            throw new Error(`Server error ${message.status_code}`);

        let entries;
        try {
            ({entries} = JSON.parse(new TextDecoder().decode(bytes.get_data())));
        } catch {
            entries = null;
        }
        if (!Array.isArray(entries))
            throw new Error('That address is not a tracker server');
        this.state = Model.applyServer(this.state, sent, entries);
        this._save();
        this.status = 'Synced';
    }

    destroy() {
        this._cancellable.cancel();
        this._session.abort();
    }
}

/** A menu row that toggles a habit without closing the menu. */
const HabitItem = GObject.registerClass(
class HabitItem extends PopupMenu.PopupBaseMenuItem {
    _init(name, onToggle) {
        super._init();
        this._onToggle = onToggle;
        this.add_child(new St.Label({
            text: name, x_expand: true, y_align: Clutter.ActorAlign.CENTER,
        }));
        this._icon = new St.Icon({style_class: 'popup-menu-icon'});
        this.add_child(this._icon);
        this.accessible_name = name;
        this.accessible_role = Atk.Role.CHECK_MENU_ITEM;
    }

    setDone(done) {
        this._icon.icon_name = done ? 'object-select-symbolic' : 'radio-symbolic';
        if (done) {
            this._icon.add_style_class_name('resolution-done');
            this.add_accessible_state(Atk.StateType.CHECKED);
        } else {
            this._icon.remove_style_class_name('resolution-done');
            this.remove_accessible_state(Atk.StateType.CHECKED);
        }
    }

    activate() {
        this._onToggle();
    }
});

/** The whole year, one cell per day. Click a day to open it. */
const YearCalendar = GObject.registerClass(
class YearCalendar extends St.DrawingArea {
    _init(onSelect) {
        super._init({style_class: 'resolution-calendar', reactive: true});
        this._onSelect = onSelect;
        this.connect('button-press-event', (_actor, event) => this._select(event));
        this.connect('touch-event', (_actor, event) =>
            event.type() === Clutter.EventType.TOUCH_BEGIN
                ? this._select(event) : Clutter.EVENT_PROPAGATE);
    }

    update(state, year, selected, today) {
        if (this._year !== year) {
            this._year = year;
            this._layout = Model.calendar(year, Shell.util_get_week_start(), 4);
        }
        this._state = state;
        this._selected = selected;
        this._today = today;
        this.accessible_name = `Calendar ${year}`;
        this.queue_repaint();
    }

    _select(event) {
        const [ok, x, y] = this.transform_stage_point(...event.get_coords());
        const cell = this.width / this._layout.width;
        const date = ok ? Model.dayAt(this._layout, x / cell, y / cell) : null;
        if (date && date <= this._today)
            this._onSelect(date);
        return Clutter.EVENT_STOP;
    }

    vfunc_repaint() {
        if (!this._layout)
            return;
        const cr = this.get_context();
        const [width] = this.get_surface_size();
        const {red, green, blue} = this.get_theme_node().get_foreground_color();
        const text = alpha => cr.setSourceRGBA(red / 255, green / 255, blue / 255, alpha);
        cr.scale(width / this._layout.width, width / this._layout.width);

        cr.setFontSize(0.85);
        text(1);
        for (const {month, x, y} of this._layout.months) {
            cr.moveTo(x + 0.1, y + 1);
            cr.showText(new Date(this._year, month, 1).toLocaleDateString(undefined, {month: 'short'}));
        }
        for (const {date, x, y} of this._layout.days) {
            const done = Model.doneCount(this._state, date);
            if (done > 0)
                cr.setSourceRGBA(0.2, 0.82, 0.48, [0, 0.35, 0.6, 1][done]);
            else
                text(date > this._today ? 0.08 : 0.25);
            cr.rectangle(x + 0.1, y + 0.1, 0.8, 0.8);
            cr.fill();
            if (date === this._selected) {
                text(1);
                cr.setLineWidth(0.12);
                cr.rectangle(x + 0.06, y + 0.06, 0.88, 0.88);
                cr.stroke();
            }
        }
        cr.$dispose();
    }
});

const Indicator = GObject.registerClass(
class Indicator extends PanelMenu.Button {
    _init(extension) {
        super._init(0.5, 'Resolution Tracker');
        this._extension = extension;
        this._settings = extension.getSettings();
        this._day = Model.dateKey(new Date());

        const box = new St.BoxLayout({style_class: 'panel-status-menu-box'});
        box.add_child(new St.Icon({
            icon_name: 'object-select-symbolic', style_class: 'system-status-icon',
        }));
        this._count = new St.Label({y_align: Clutter.ActorAlign.CENTER});
        box.add_child(this._count);
        this.add_child(box);

        this._buildMenu();
        this._tracker = new Tracker(this._settings, () => this._refresh());
        this._refresh();
        this._tracker.sync();

        this._settingsId = this._settings.connect('changed', () => this._tracker.sync());
        this._timer = GLib.timeout_add_seconds(GLib.PRIORITY_DEFAULT, SYNC_INTERVAL_SECONDS, () => {
            this._refresh();
            this._tracker.sync();
            return GLib.SOURCE_CONTINUE;
        });
        this.menu.connect('open-state-changed', (_menu, open) => {
            if (open) {
                this._day = Model.dateKey(new Date());
                this._refresh();
                this._tracker.sync();
            }
        });
    }

    _iconButton(icon, name, onClick) {
        const button = new St.Button({
            style_class: 'icon-button resolution-button',
            child: new St.Icon({icon_name: icon, icon_size: 16}),
            accessible_name: name,
            can_focus: true,
            y_align: Clutter.ActorAlign.CENTER,
        });
        button.connect('clicked', onClick);
        return button;
    }

    _buildMenu() {
        const row = () => {
            const item = new PopupMenu.PopupBaseMenuItem({reactive: false, can_focus: false});
            // Keep normal text color: these rows are not disabled, only not clickable as a whole.
            item.remove_style_class_name('popup-inactive-menu-item');
            item.remove_style_pseudo_class('insensitive');
            this.menu.addMenuItem(item);
            return item;
        };

        const nav = row();
        nav.add_child(this._iconButton('go-previous-symbolic', 'Previous day', () => this._moveDay(-1)));
        this._dayLabel = new St.Label({
            style_class: 'resolution-day',
            x_expand: true,
            x_align: Clutter.ActorAlign.CENTER,
            y_align: Clutter.ActorAlign.CENTER,
        });
        nav.add_child(this._dayLabel);
        this._next = this._iconButton('go-next-symbolic', 'Next day', () => this._moveDay(1));
        nav.add_child(this._next);

        this._habitItems = new Map();
        for (const {id, name} of Model.HABITS.filter(h => h.id !== 'sleep')) {
            const item = new HabitItem(name, () => {
                const done = Model.isDone(this._tracker.state, this._day, id);
                this._tracker.set(this._day, id, done ? 0 : 1);
            });
            this._habitItems.set(id, item);
            this.menu.addMenuItem(item);
        }

        const sleep = row();
        sleep.add_child(new St.Label({
            text: 'Sleep last night', x_expand: true, y_align: Clutter.ActorAlign.CENTER,
        }));
        sleep.add_child(this._iconButton('list-remove-symbolic', 'Less sleep', () => this._stepSleep(-0.5)));
        this._sleepLabel = new St.Label({
            style_class: 'resolution-sleep', y_align: Clutter.ActorAlign.CENTER,
        });
        sleep.add_child(this._sleepLabel);
        sleep.add_child(this._iconButton('list-add-symbolic', 'More sleep', () => this._stepSleep(0.5)));

        this.menu.addMenuItem(new PopupMenu.PopupSeparatorMenuItem());

        this._calendar = new YearCalendar(date => {
            this._day = date;
            this._refresh();
        });
        row().add_child(this._calendar);

        this._stats = new St.Label({x_expand: true});
        row().add_child(this._stats);
        this.menu.addMenuItem(new PopupMenu.PopupSeparatorMenuItem());
        this._status = new St.Label({style_class: 'resolution-status', x_expand: true});
        row().add_child(this._status);
        this.menu.addAction('Settings', () => this._extension.openPreferences());
    }

    _moveDay(days) {
        const next = Model.addDays(this._day, days);
        if (next <= Model.dateKey(new Date()))
            this._day = next;
        this._refresh();
    }

    _stepSleep(delta) {
        const value = Model.getValue(this._tracker.state, this._day, 'sleep');
        this._tracker.set(this._day, 'sleep', Model.stepSleep(value, delta));
    }

    _refresh() {
        const {state, status} = this._tracker;
        const today = Model.dateKey(new Date());
        this._count.text = `${Model.doneCount(state, today)}/${Model.HABITS.length}`;

        const format = (key, options) =>
            new Date(`${key}T12:00:00`).toLocaleDateString(undefined, options);
        this._dayLabel.text = this._day === today
            ? 'Today'
            : format(this._day, {weekday: 'long', day: 'numeric', month: 'long'});
        this._next.reactive = this._day < today;
        this._next.opacity = this._day < today ? 255 : 80;

        for (const [id, item] of this._habitItems)
            item.setDone(Model.isDone(state, this._day, id));
        const sleep = Model.getValue(state, this._day, 'sleep');
        this._sleepLabel.text = sleep === null ? '–' : `${sleep} h`;
        if (Model.isDone(state, this._day, 'sleep'))
            this._sleepLabel.add_style_class_name('resolution-done');
        else
            this._sleepLabel.remove_style_class_name('resolution-done');

        const year = Model.calendarYear(this._day);
        this._calendar.update(state, year, this._day, today);
        this._stats.text =
            `Streak: ${Model.streak(state, today)}   ·   Perfect days in ${year}: ${Model.perfectDays(state, year)}`;
        this._status.text = status;
        this._status.visible = status !== '';
    }

    destroy() {
        if (this._timer)
            GLib.source_remove(this._timer);
        this._timer = null;
        if (this._settingsId)
            this._settings.disconnect(this._settingsId);
        this._settingsId = null;
        this._tracker?.destroy();
        super.destroy();
    }
});

export default class ResolutionTrackerExtension extends Extension {
    enable() {
        this._indicator = new Indicator(this);
        Main.panel.addToStatusArea(this.uuid, this._indicator);
    }

    disable() {
        this._indicator?.destroy();
        this._indicator = null;
    }
}
