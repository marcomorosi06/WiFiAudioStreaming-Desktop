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

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * The security notice: WFAS v3 encrypts, but the encryption is experimental,
 * written by a student, and must be treated as not secure; no warranty, as in
 * the EUPL. The window shows it after the welcome screen and the changelog,
 * on a first install and on an update, and the app starts only once it is
 * accepted. The command line asks for it in the terminal the first time
 * WFAS v3 is needed. Until then Wfas3Desktop.ensure does not start WFAS v3.
 */
object SecurityNotice {
    /** Raise it when the text changes in substance: everyone sees it again. */
    const val VERSION = 1

    fun accepted(): Boolean = SettingsRepository.securityNoticeVersion() >= VERSION

    fun accept() = SettingsRepository.setSecurityNoticeVersion(VERSION)

    /** The points of the notice, in order: icon, title key, text key. */
    internal val points: List<Triple<ImageVector, String, String>> = listOf(
        Triple(Icons.Outlined.Lock, "security_notice_p1_title", "security_notice_p1"),
        Triple(Icons.Outlined.School, "security_notice_p2_title", "security_notice_p2"),
        Triple(Icons.Outlined.ReportProblem, "security_notice_p3_title", "security_notice_p3"),
        Triple(Icons.Outlined.Usb, "security_notice_p4_title", "security_notice_p4"),
        Triple(Icons.Outlined.Gavel, "security_notice_p5_title", "security_notice_p5"),
    )

    /** The notice as plain text, for the terminal. */
    fun plainText(): String = buildString {
        appendLine(Strings.get("security_notice_title").uppercase())
        appendLine()
        appendLine(Strings.get("security_notice_lead"))
        for ((_, t, d) in points) {
            appendLine()
            appendLine("* " + Strings.get(t))
            appendLine("  " + Strings.get(d))
        }
    }

    /**
     * Command line: true if the notice is accepted, asking for it in the
     * terminal when it is not. Without a terminal (a script, a service) it
     * cannot be asked: the notice is printed and the answer is no.
     */
    fun ensureAcceptedInTerminal(): Boolean {
        if (accepted()) return true
        System.err.println()
        System.err.println(plainText())
        val console = System.console()
        if (console == null) {
            System.err.println(Strings.get("security_notice_cli_no_terminal"))
            return false
        }
        val answer = console.readLine("%s ", Strings.get("security_notice_cli_ask"))?.trim()?.lowercase()
        if (answer != null && answer in Strings.get("security_notice_cli_yes_words").split(',').map { it.trim().lowercase() }) {
            accept()
            return true
        }
        System.err.println(Strings.get("security_notice_cli_declined"))
        return false
    }
}

/**
 * The notice as a full screen over the window. In [asking] mode it has
 * "I understand, continue" ([onAccept]) and "Close the app" ([onDismiss]);
 * otherwise (shown again from the settings) a single Close, also on Escape.
 */
@Composable
fun SecurityNoticeScreen(visible: Boolean, asking: Boolean, onAccept: () -> Unit, onDismiss: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(visible) {
        if (visible) {
            delay(60)
            runCatching { focus.requestFocus() }
        }
    }
    AnimatedVisibility(visible = visible, enter = fadeIn(tween(320)), exit = fadeOut(tween(220))) {
        val scheme = MaterialTheme.colorScheme
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.background)
                // Never accepted by a key: only Escape, and only to close it when reading.
                .onPreviewKeyEvent {
                    if (!asking && it.type == KeyEventType.KeyDown && it.key == Key.Escape) { onDismiss(); true } else false
                }
                .focusRequester(focus)
                .focusable()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 16.dp)
                ) {
                    BlobIcon(Icons.Outlined.GppMaybe, toneOf(Hue.Red), blob = Blob.ALERT, size = 72.dp)
                    Spacer(Modifier.height(20.dp))
                    Overline(Strings.get("security_notice_overline"), color = scheme.error)
                    Text(
                        Strings.get("security_notice_title"),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(Strings.get("security_notice_lead"), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
                    Spacer(Modifier.height(20.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SecurityNotice.points.forEachIndexed { i, (icon, t, d) ->
                            NoticePoint(icon, Strings.get(t), Strings.get(d), hue = pointHues[i], strong = i == 2, first = i == 0, last = i == SecurityNotice.points.lastIndex)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(Strings.get("security_notice_footer"), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)
                ) {
                    if (asking) {
                        OutlinedButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                            Text(Strings.get("security_notice_decline"))
                        }
                        Button(onClick = onAccept, modifier = Modifier.height(48.dp)) {
                            Text(Strings.get("security_notice_accept"), fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                            Text(Strings.get("security_notice_close"), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

/** The colour of each point, in the order of SecurityNotice.points: the third one is the warning. */
private val pointHues = listOf(Hue.Secondary, Hue.Tertiary, Hue.Red, Hue.Primary, Hue.Neutral)

/** One point: a glyph on a blob, a title and its text, on a slat of the group. */
@Composable
private fun NoticePoint(icon: ImageVector, title: String, text: String, hue: Hue, strong: Boolean, first: Boolean, last: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val big = 24.dp
    val small = 6.dp
    val shape = RoundedCornerShape(
        topStart = if (first) big else small, topEnd = if (first) big else small,
        bottomStart = if (last) big else small, bottomEnd = if (last) big else small
    )
    val tone = toneOf(hue)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (strong) scheme.errorContainer.copy(alpha = 0.35f) else scheme.surfaceContainer, shape)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        BlobIcon(icon, tone, blob = if (strong) Blob.ALERT else Blob.DONE, size = 40.dp)
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (strong) scheme.error else scheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
    }
}
