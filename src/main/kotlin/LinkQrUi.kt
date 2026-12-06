/*
 * Copyright (c) 2026 Marco Morosi
 *
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by
 * the European Commission - subsequent versions of the EUPL (the "Licence");
 * You may not use this work except in compliance with the Licence.
 * You may obtain a copy of the Licence at:
 *
 * https://joinup.ec.europa.eu/software/page/eupl
 */

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** A web page to hand over to a phone: the name on its tab and its address. */
data class QrLink(val label: String, val url: String)

/**
 * A QR code of a public web page, so a phone opens it with its camera
 * instead of someone typing the address. The code is drawn here, on this
 * computer: nothing is asked of any server to make it. With more than one
 * page, tabs choose which one the code carries.
 */
@Composable
fun LinkQrDialog(links: List<QrLink>, onDismiss: () -> Unit) {
    if (links.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    var index by remember { mutableStateOf(0) }
    var plain by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    val link = links[index.coerceIn(0, links.lastIndex)]

    LaunchedEffect(copied) {
        if (copied) { delay(1800); copied = false }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = Strings.get("link_qr_title"),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = Strings.get("link_qr_body"),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = scheme.onSurfaceVariant
                )
                if (links.size > 1) {
                    Spacer(Modifier.height(14.dp))
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        links.forEachIndexed { i, l ->
                            SegmentedButton(
                                selected = i == index,
                                onClick = { index = i; copied = false },
                                shape = SegmentedButtonDefaults.itemShape(i, links.size)
                            ) { Text(l.label, maxLines = 1) }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                HttpQrPlate(url = link.url, plain = plain, onTogglePlain = { plain = !plain })
                Spacer(Modifier.height(10.dp))
                Text(
                    text = Strings.get(if (plain) "http_qr_tap_colour" else "http_qr_tap_plain"),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    color = scheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = scheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = link.url,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = scheme.onSecondaryContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString(link.url))
                            copied = true
                        }) {
                            Icon(
                                if (copied) Icons.Outlined.CheckCircle else Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                tint = scheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                Strings.get(if (copied) "http_qr_copied" else "copy_url"),
                                color = scheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text(Strings.get("http_qr_done")) }
        },
        dismissButton = {
            TextButton(onClick = { openUrl(link.url) }) {
                Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(Strings.get("open_in_browser"))
            }
        }
    )
}
