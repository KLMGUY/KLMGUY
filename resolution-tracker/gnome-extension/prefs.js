import Adw from 'gi://Adw';

import {ExtensionPreferences} from 'resource:///org/gnome/Shell/Extensions/js/extensions/prefs.js';

export default class ResolutionTrackerPreferences extends ExtensionPreferences {
    fillPreferencesWindow(window) {
        const settings = this.getSettings();
        const page = new Adw.PreferencesPage();
        const group = new Adw.PreferencesGroup({
            title: 'Sync server',
            description: 'The server installer prints the token. Press Enter to apply a change.',
        });
        const url = new Adw.EntryRow({title: 'Address', show_apply_button: true});
        const token = new Adw.PasswordEntryRow({title: 'Token', show_apply_button: true});
        for (const [row, key] of [[url, 'server-url'], [token, 'token']]) {
            row.text = settings.get_string(key);
            row.connect('apply', () => settings.set_string(key, row.text.trim()));
            group.add(row);
        }
        page.add(group);
        window.add(page);
        window._settings = settings;
    }
}
