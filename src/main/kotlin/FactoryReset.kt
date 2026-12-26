/*
 * Copyright (c) 2026 Marco Morosi
 *
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by
 * the European Commission - subsequent versions of the EUPL (the "Licence");
 * You may not use this work except in compliance with the Licence.
 * You may obtain a copy of the Licence at:
 *
 * https://joinup.ec.europa.eu/software/page/eupl
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the Licence is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the Licence for the specific language governing permissions and
 * limitations under the Licence.
 */

/**
 * Back to a fresh install, for the window (Reset All Settings) and the
 * command line (wfas config reset): every WFAS v3 key and pairing is erased,
 * the first-run screens come back (the welcome screen, the changelog, the
 * security notice, the welcome of the command line), the random address told
 * to Snapcast is forgotten, and the settings go back to their defaults. The
 * window resets its own copy of the settings; the command line writes the
 * defaults to the file.
 *
 * The pairings go first: while another process of this app holds them (the
 * window, a server started from the command line) nothing is erased and
 * nothing else changes, so a reset never leaves half of it done.
 */
object FactoryReset {

    /** Erase pairings and keys, then forget the first-run screens. False (nothing changed) if they are in use. */
    fun eraseAndForget(): Boolean {
        if (!Wfas3Desktop.eraseAll()) return false
        SnapcastIdentity.forget()
        SettingsRepository.resetFirstRun()
        return true
    }

    /** The command line: as [eraseAndForget], then the default settings written to the file. */
    fun all(): Boolean {
        if (!eraseAndForget()) return false
        SettingsRepository.saveSettings(ConfigManager.DEFAULTS)
        return true
    }
}
