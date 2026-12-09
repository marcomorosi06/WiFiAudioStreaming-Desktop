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

/**
 * The build check of the help: every option the parser accepts is documented,
 * nothing documented is refused, no entry is written twice in a topic, the
 * topic list in the text is the real one, and every 'wfas help <topic>' in an
 * example or a "see also" reaches a topic.
 */
fun main() {
    val parser = CliHelpCoverage.parserTokens()
    val documented = CliHelpModel.allTokens()
    val missing = CliHelpCoverage.missingTokens().sorted()
    val stale = CliHelpCoverage.staleTokens().sorted()

    val duplicates = CliHelpModel.topics.flatMap { t ->
        t.blocks.flatMap { b -> b.entries.map { it.syntax } }
            .groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            .map { t.key + ": " + it }
    }.sorted()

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

    // Every command has a topic that 'wfas help <command>' and '--help' reach.
    val commandsWithoutTopic = CliGrammar.COMMANDS.filter { CliHelpModel.byKey(CliGrammar.helpTopicOf(it)) == null }

    val helpRefs = CliHelpModel.topics.flatMap { t -> t.examples.map { it.first } + t.seeAlso.map { "wfas help $it" } }
        .mapNotNull { Regex("""wfas help ([a-z0-9-]+)""").find(it)?.groupValues?.get(1) }
        .filter { it != "all" && CliHelpModel.byKey(it) == null }
        .distinct().sorted()

    println("help coverage: ${parser.size} options in the parser, ${documented.size} tokens documented")
    topicList.forEach { println("  FAIL the topic list is out of date: $it") }
    clashes.forEach { println("  FAIL a topic name is used twice: $it") }
    commandsWithoutTopic.forEach { println("  FAIL 'wfas help $it' reaches no topic") }
    helpRefs.forEach { println("  FAIL 'wfas help $it' reaches no topic") }
    missing.forEach { println("  FAIL accepted by the parser, absent from the help: $it") }
    stale.forEach { println("  FAIL documented but not accepted by the parser: $it") }
    duplicates.forEach { println("  FAIL the same syntax appears twice in a topic: $it") }

    val failures = missing.size + stale.size + duplicates.size + topicList.size + clashes.size +
        helpRefs.size + commandsWithoutTopic.size
    if (failures == 0) println("  ok   help and parser agree")
    kotlin.system.exitProcess(if (failures == 0) 0 else 1)
}
