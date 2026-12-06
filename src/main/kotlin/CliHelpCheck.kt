/*
 * Copyright (c) 2026 Marco Morosi
 *
 * Licensed under the EUPL, Version 1.2 or – as soon they will be approved by
 * the European Commission - subsequent versions of the EUPL (the "Licence");
 * You may not use this work except in compliance with the Licence.
 * You may obtain a copy of the Licence at:
 *
 * https://joinup.ec.europa.eu/software/page/eupl
 */

import java.io.File

fun main(args: Array<String>) {
    val source = File(args.getOrNull(0) ?: "src/main/kotlin/CliArgs.kt")
    if (!source.isFile) {
        System.err.println("CliArgs.kt not found at ${source.path}")
        kotlin.system.exitProcess(1)
    }

    val parser = CliHelpCoverage.parserTokens(source)
    val documented = CliHelpModel.allTokens()
    val missing = (parser - documented).sorted()
    val stale = documented.filter { it.startsWith("--") && it !in parser }.sorted()

    val duplicates = CliHelpModel.topics.flatMap { t ->
        t.blocks.flatMap { b -> b.entries.map { it.syntax } }
            .groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            .map { t.key + ": " + it }
    }.sorted()

    // The topic list written in the reference must be the real one, in order.
    val keys = CliHelpModel.topics.joinToString(", ") { it.key }
    val topicList = if (CliHelpModel.TOPIC_KEYS_TEXT == keys) emptyList()
        else listOf("TOPIC_KEYS_TEXT says '${CliHelpModel.TOPIC_KEYS_TEXT}', the topics are '$keys'")

    // An alias that is also a key, or the alias of two topics, can never reach
    // the second topic: byKey() returns the first match.
    val names = CliHelpModel.topics.flatMap { t -> (listOf(t.key) + t.aliases).map { it to t.key } }
    val clashes = names.groupBy({ it.first }, { it.second })
        .filterValues { it.size > 1 }
        .map { (name, owners) -> "'$name' names ${owners.joinToString(" and ")}" }
        .sorted()

    // Every 'wfas --help <name>' in an example must reach a topic.
    val helpRefs = CliHelpModel.topics.flatMap { t -> t.examples.map { it.first } + t.seeAlso.map { "wfas --help $it" } }
        .mapNotNull { Regex("""wfas --help ([a-z0-9-]+)""").find(it)?.groupValues?.get(1) }
        .filter { it != "all" && CliHelpModel.byKey(it) == null }
        .distinct().sorted()

    println("help coverage: ${parser.size} long options in the parser, ${documented.size} tokens documented")
    topicList.forEach { println("  FAIL the topic list of --help <topic> is out of date: $it") }
    clashes.forEach { println("  FAIL a topic name is used twice: $it") }
    helpRefs.forEach { println("  FAIL 'wfas --help $it' reaches no topic") }

    missing.forEach { println("  FAIL accepted by the parser, absent from the help: $it") }
    stale.forEach { println("  FAIL documented but not accepted by the parser: $it") }
    duplicates.forEach { println("  FAIL the same syntax appears in two help entries: $it") }

    val failures = missing.size + stale.size + duplicates.size + topicList.size + clashes.size + helpRefs.size
    if (failures == 0) println("  ok   help and parser agree")
    kotlin.system.exitProcess(if (failures == 0) 0 else 1)
}
