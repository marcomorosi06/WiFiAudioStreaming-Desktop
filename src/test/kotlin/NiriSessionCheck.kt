/*
 * Copyright (c) 2027 Marco Morosi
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
 *
 * --------------------------------------------------------------------------
 * NiriSessionCheck.kt
 *
 * The niri workaround of the window (fixAwtResizeOnNiri in Main.kt) must be on
 * for niri only: under a window manager that frames the windows it would
 * misplace them.
 */

fun niriSessionChecks() {
    println("== niri session ==")
    val socket = "/run/user/1000/niri.wayland-1.1234.sock"

    check("niri", isNiriSession("niri", null))
    check("niri, with its socket", isNiriSession("niri", socket))
    check("any case", isNiriSession("Niri", null))
    check("first of a list", isNiriSession("niri:GNOME", null))
    check("last of a list", isNiriSession("ubuntu:GNOME:niri", null))
    check("spaces around the name", isNiriSession("GNOME: niri ", null))

    check("no desktop named, niri socket (niri without --session)", isNiriSession(null, socket))
    check("empty desktop, niri socket", isNiriSession("", socket))

    check("another desktop", !isNiriSession("KDE", null))
    check("another desktop wins over a socket left over", !isNiriSession("GNOME", socket))
    check("a name that only contains niri", !isNiriSession("notniri:niri-like", null))
    check("nothing set", !isNiriSession(null, null))
    check("both empty", !isNiriSession("", ""))
}
