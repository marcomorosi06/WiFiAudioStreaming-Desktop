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
 * An item picked by its number in a list (a pairing, a DLNA renderer, a
 * Snapcast server or client): a plain number, "2". "#2" is still accepted,
 * but an unquoted # starts a comment in bash, zsh, fish and PowerShell, so
 * 'wfas client #2' reaches wfas as 'wfas client': the help shows plain
 * numbers. Callers try exact names first, so an item called "2" is found by
 * its name.
 */
object CliSelector {
    /** The 1-based number in [raw] ("2" or "#2"), or null if it is not one. */
    fun number(raw: String): Int? {
        val t = raw.trim().removePrefix("#")
        if (t.isEmpty() || !t.all { it in '0'..'9' }) return null
        return t.toIntOrNull()?.takeIf { it >= 1 }
    }
}
