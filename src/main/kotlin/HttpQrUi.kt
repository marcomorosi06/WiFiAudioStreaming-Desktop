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

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * A QR code that opens the HTTP stream in any browser: listeners on the same
 * network scan it with a phone camera, with no app to install and no address
 * to type. The code carries only the address, never a key.
 *
 * Clicking the code switches to a plain black and white version, easier for
 * old cameras and dim rooms.
 */
@Composable
fun HttpQrDialog(url: String, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    var plain by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) { delay(1800); copied = false }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = Strings.get("http_qr_title"),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = Strings.get("http_qr_body"),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = scheme.onSurfaceVariant
                )

                Spacer(Modifier.height(18.dp))

                HttpQrPlate(url = url, plain = plain, onTogglePlain = { plain = !plain })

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
                            text = url,
                            style = MaterialTheme.typography.titleSmall,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString(url))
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

                Spacer(Modifier.height(10.dp))

                Text(
                    text = Strings.get("http_qr_network_note"),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    color = scheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text(Strings.get("http_qr_done")) }
        },
        dismissButton = {
            TextButton(onClick = { openUrl(url) }) {
                Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(Strings.get("open_in_browser"))
            }
        }
    )
}

@Composable
internal fun HttpQrPlate(url: String, plain: Boolean, onTogglePlain: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val plate = if (plain) Color.White else lerp(scheme.secondaryContainer, Color.White, 0.93f)
    val palette = remember(scheme) {
        listOf(
            scheme.primary, scheme.secondary, scheme.tertiary,
            scheme.onPrimaryContainer, scheme.onSecondaryContainer, scheme.onTertiaryContainer
        )
    }
    val corner by animateDpAsState(
        targetValue = if (plain) 18.dp else 46.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "HttpQrPlateCorner"
    )

    Box(modifier = Modifier.size(280.dp), contentAlignment = Alignment.Center) {
        // The halo turns slowly and settles into a softer shape in plain mode.
        MorphingBlob(
            blob = if (plain) Blob.CIRCLE else Blob.DONE,
            color = scheme.secondary.copy(alpha = if (plain) 0.08f else 0.16f),
            modifier = Modifier.size(276.dp),
            spin = !plain
        )

        Box(
            modifier = Modifier
                .size(220.dp)
                .clip(RoundedCornerShape(corner))
                .background(plate)
                .clickable(onClick = onTogglePlain),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = plain,
                transitionSpec = {
                    (fadeIn(tween(200)) + scaleIn(initialScale = 0.92f))
                        .togetherWith(fadeOut(tween(130)) + scaleOut(targetScale = 0.92f))
                },
                label = "HttpQrStyle"
            ) { isPlain ->
                QrCodeCanvas(
                    content = url,
                    modifier = Modifier.size(184.dp),
                    palette = palette,
                    ringColor = scheme.primary,
                    eyeColor = scheme.tertiary,
                    plateColor = plate,
                    plain = isPlain,
                    minContrast = 5f,
                    quietZoneModules = if (isPlain) 2 else 0
                )
            }
        }
    }
}
