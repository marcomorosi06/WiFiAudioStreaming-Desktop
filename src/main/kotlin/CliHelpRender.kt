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

import kotlin.math.min

/**
 * 'wfas help': plain text, the same whether it goes to a terminal, a pipe or
 * a file. Colour only on a terminal (and never with NO_COLOR).
 */
object CliHelp {

    private const val ESC = "\u001B"
    private val PREFORMATTED = Regex("\\S {2,}\\S")

    private var color = false

    private fun bold(t: String) = if (color) "$ESC[1m$t$ESC[0m" else t
    private fun dim(t: String)  = if (color) "$ESC[2m$t$ESC[0m" else t

    fun show(topicArg: String?, json: Boolean, version: String) {
        if (json) { println(renderJson(version)); return }
        color = System.console() != null && Ansi.enabled

        val arg = topicArg?.trim().orEmpty()
        if (arg.isEmpty()) { printLines(renderOverview(version)); return }
        if (arg.equals("all", true)) { printLines(renderAll(version)); return }
        val topic = CliHelpModel.byKey(arg)
        if (topic == null) {
            System.err.println("wfas: no help topic '$arg'.")
            System.err.println("Topics: ${CliHelpModel.TOPIC_KEYS_TEXT}. A command name works too, as 'wfas help rtp'.")
            kotlin.system.exitProcess(ExitCode.USAGE_ERROR)
        }
        printLines(renderTopic(topic, version))
    }

    private fun printLines(lines: List<String>) {
        val sb = StringBuilder()
        for (l in lines) sb.append(l.trimEnd()).append('\n')
        print(sb)
        System.out.flush()
    }

    private fun textWidth(): Int {
        val c = TerminalSize.columns
        return if (c < 40) 78 else min(c - 1, 96).coerceAtLeast(50)
    }

    private fun wrap(text: String, width: Int, preserve: Boolean = false): List<String> {
        val out = ArrayList<String>()
        for (para in text.split("\n")) {
            if (para.isBlank()) { out.add(""); continue }
            if (preserve && (PREFORMATTED.containsMatchIn(para) || para.startsWith(" "))) {
                out.add(para); continue
            }
            val words = para.trim().split(Regex("\\s+"))
            val line = StringBuilder()
            for (w in words) {
                if (line.isNotEmpty() && line.length + 1 + w.length > width) {
                    out.add(line.toString()); line.setLength(0)
                }
                if (line.isNotEmpty()) line.append(' ')
                line.append(w)
            }
            if (line.isNotEmpty()) out.add(line.toString())
        }
        return out
    }

    private fun indented(text: String, width: Int, pad: String, preserve: Boolean = false): List<String> =
        wrap(text, width - pad.length, preserve).map { if (it.isEmpty()) "" else pad + it }

    private fun body(e: HelpEntry): String =
        if (e.default != null) e.brief.trimEnd() + "  [" + e.default + "]" else e.brief

    private fun renderEntries(entries: List<HelpEntry>, width: Int, indent: String): List<String> {
        val out = ArrayList<String>()
        val longest = entries.maxOfOrNull { it.syntax.length } ?: 0
        val col = indent.length + min(longest, 22) + 2
        val chunks = entries.map { e ->
            val piece = ArrayList<String>()
            val text = wrap(body(e), width - col)
            if (indent.length + e.syntax.length + 2 > col) {
                piece.add(indent + bold(e.syntax))
                text.forEach { piece.add(" ".repeat(col) + it) }
            } else {
                val pad = " ".repeat(col - indent.length - e.syntax.length)
                piece.add(indent + bold(e.syntax) + pad + text.firstOrNull().orEmpty())
                text.drop(1).forEach { piece.add(" ".repeat(col) + it) }
            }
            e.detail?.let { d ->
                piece.add("")
                piece.addAll(indented(d, width, " ".repeat(col), preserve = true))
            }
            piece to (e.detail != null)
        }
        chunks.forEachIndexed { i, (piece, detailed) ->
            if (i > 0 && (detailed || chunks[i - 1].second)) out.add("")
            out.addAll(piece)
        }
        return out
    }

    private fun renderExamples(examples: List<Pair<String, String>>, width: Int): List<String> {
        if (examples.isEmpty()) return emptyList()
        val longest = examples.maxOf { it.first.length }
        val col = min(longest, width - 24) + 4
        val out = ArrayList<String>()
        for ((cmd, note) in examples) {
            if (cmd.length + 2 > col) {
                out.add("  $cmd")
                out.add(" ".repeat(col) + dim("# $note"))
            } else {
                out.add("  " + cmd + " ".repeat(col - 2 - cmd.length) + dim("# $note"))
            }
        }
        return out
    }

    private fun renderFiles(): List<String> {
        val files = ConfigPaths.describeForHelp()
        val w = files.maxOf { it.second.length }
        return files.map { (label, path) -> "  " + path.padEnd(w) + "  " + dim(label) }
    }

    private fun header(version: String): List<String> = listOf(
        bold("WiFi Audio Streaming $version") + "  " + dim("(c) 2026 Marco Morosi"),
        CliHelpModel.TAGLINE
    )

    /** 'wfas help' alone: how to call it, the commands, the topics. */
    fun renderOverview(version: String): List<String> {
        val out = ArrayList<String>()
        out.addAll(header(version))
        out.add("")
        out.add(bold("USAGE"))
        CliHelpModel.SYNOPSIS.forEach { out.add("  $it") }
        out.add("")
        out.add(bold("COMMANDS"))
        val cw = CliHelpModel.COMMANDS.maxOf { it.first.length } + 2
        CliHelpModel.COMMANDS.forEach { (c, note) -> out.add("  " + c.padEnd(cw) + dim(note)) }
        out.add("")
        out.add(bold("HELP TOPICS"))
        val tw = CliHelpModel.topics.maxOf { it.key.length } + 2
        CliHelpModel.topics.forEach { t -> out.add("  " + t.key.padEnd(tw) + t.title + dim("  " + t.tagline)) }
        out.add("")
        out.add("  wfas help <topic>   one topic (a command name works too: 'wfas help rtp')")
        out.add("  wfas help all       everything;  man wfas  the same as a manual page")
        return out
    }

    fun renderTopic(topic: HelpTopic, version: String, withHeader: Boolean = true): List<String> {
        val width = textWidth()
        val out = ArrayList<String>()
        if (withHeader) { out.addAll(header(version)); out.add("") }
        out.add(bold(topic.title.uppercase()) + "  " + dim(topic.tagline))
        topic.intro?.let { out.add(""); out.addAll(wrap(it, width)) }
        for (b in topic.blocks) {
            out.add("")
            b.heading?.let { out.add(bold(it)) }
            // One blank line between the intro and the entries, none when the
            // block has no entries: the next block starts with its own.
            b.intro?.let { out.addAll(indented(it, width, "  ")); if (b.entries.isNotEmpty()) out.add("") }
            if (b.entries.isNotEmpty()) out.addAll(renderEntries(b.entries, width, "  "))
            b.outro?.let { out.add(""); out.addAll(indented(it, width, "  ")) }
        }
        if (topic.examples.isNotEmpty()) {
            out.add("")
            out.add(bold("Examples"))
            out.addAll(renderExamples(topic.examples, width))
        }
        if (topic.seeAlso.isNotEmpty()) {
            out.add("")
            out.add(dim("See also: " + topic.seeAlso.joinToString(", ") { "wfas help $it" }))
        }
        return out
    }

    fun renderAll(version: String): List<String> {
        val width = textWidth()
        val out = ArrayList<String>()
        out.addAll(header(version))
        out.add("")
        out.add(bold("USAGE"))
        CliHelpModel.SYNOPSIS.forEach { out.add("  $it") }
        out.add("")
        out.add(bold("COMMANDS"))
        val cw = CliHelpModel.COMMANDS.maxOf { it.first.length } + 2
        CliHelpModel.COMMANDS.forEach { (c, note) -> out.add("  " + c.padEnd(cw) + dim(note)) }
        for (t in CliHelpModel.topics) {
            out.add("")
            out.addAll(renderTopic(t, version, withHeader = false))
        }
        out.add("")
        out.add(bold("ENVIRONMENT"))
        val ew = CliHelpModel.ENVIRONMENT.maxOf { it.first.length }.coerceAtMost(22) + 2
        CliHelpModel.ENVIRONMENT.forEach { (name, meaning) ->
            val text = wrap(meaning, width - ew - 2)
            if (name.length + 2 > ew) {
                out.add("  " + bold(name))
                text.forEach { out.add(" ".repeat(ew + 2) + it) }
            } else {
                out.add("  " + bold(name) + " ".repeat(ew - name.length) + text.firstOrNull().orEmpty())
                text.drop(1).forEach { out.add(" ".repeat(ew + 2) + it) }
            }
        }
        out.add("")
        out.add(bold("FILES"))
        out.addAll(renderFiles())
        out.add("")
        out.addAll(indented(
            "Another settings file with --config <path>, none with --no-config; 'wfas config path' prints it.",
            width, "  "))
        out.add("")
        out.add("See 'man wfas' for the same reference as a manual page.")
        out.add("")
        out.add("Licensed under the EUPL, Version 1.2")
        val lw = CliHelpModel.LINKS.maxOf { it.first.length } + 3
        CliHelpModel.LINKS.forEach { (label, url) -> out.add("  " + (label + ":").padEnd(lw) + url) }
        return out
    }

    private fun jsonString(s: String?): String {
        if (s == null) return "null"
        val sb = StringBuilder("\"")
        for (c in s) when (c) {
            '"'  -> sb.append("\\\"")
            '\\' -> sb.append("\\\\")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            else -> if (c < ' ') sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
        }
        return sb.append('"').toString()
    }

    fun renderJson(version: String): String {
        val sb = StringBuilder()
        sb.append("{\"version\":").append(jsonString(version))
        sb.append(",\"tagline\":").append(jsonString(CliHelpModel.TAGLINE))
        sb.append(",\"schema\":").append(CliJson.SCHEMA)
        sb.append(",\"synopsis\":[")
        sb.append(CliHelpModel.SYNOPSIS.joinToString(",") { jsonString(it) })
        sb.append("],\"topics\":[")
        sb.append(CliHelpModel.topics.joinToString(",") { t ->
            val blocks = t.blocks.joinToString(",") { b ->
                val entries = b.entries.joinToString(",") { e ->
                    "{\"syntax\":" + jsonString(e.syntax) +
                    ",\"brief\":" + jsonString(e.brief) +
                    ",\"default\":" + jsonString(e.default) +
                    ",\"detail\":" + jsonString(e.detail) +
                    ",\"tokens\":[" + e.tokens.joinToString(",") { jsonString(it) } + "]}"
                }
                "{\"heading\":" + jsonString(b.heading) +
                ",\"intro\":" + jsonString(b.intro) +
                ",\"outro\":" + jsonString(b.outro) +
                ",\"entries\":[" + entries + "]}"
            }
            val examples = t.examples.joinToString(",") { (c, n) ->
                "{\"command\":" + jsonString(c) + ",\"note\":" + jsonString(n) + "}"
            }
            "{\"key\":" + jsonString(t.key) +
            ",\"title\":" + jsonString(t.title) +
            ",\"tagline\":" + jsonString(t.tagline) +
            ",\"aliases\":[" + t.aliases.joinToString(",") { jsonString(it) } + "]" +
            ",\"intro\":" + jsonString(t.intro) +
            ",\"blocks\":[" + blocks + "]" +
            ",\"examples\":[" + examples + "]" +
            ",\"seeAlso\":[" + t.seeAlso.joinToString(",") { jsonString(it) } + "]}"
        })
        sb.append("]}")
        return sb.toString()
    }
}
