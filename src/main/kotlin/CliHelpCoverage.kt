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
 * The options the parser accepts are the ones in the tables of CliGrammar:
 * the help must document exactly those, no more and no fewer.
 */
object CliHelpCoverage {

    val INTERNAL: Set<String> = setOf("--cli-no-args", "--fred")

    fun parserTokens(): Set<String> = CliGrammar.allOptionNames() - INTERNAL

    fun missingTokens(): Set<String> = parserTokens() - CliHelpModel.allTokens()

    fun staleTokens(): Set<String> =
        CliHelpModel.allTokens().filter { it.startsWith("-") && it !in parserTokens() }.toSet()
}
