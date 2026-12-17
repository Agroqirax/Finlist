// jellyfin-fork: shows the fork's name and Jellyfin wording in every shared string catalog. The build rewrites a copy,
// so the sources stay identical to upstream and the locale catalogs that Weblate owns are never edited.
tasks.register<Sync>("rebrandComposeResources") {
    // These strings credit upstream Metrolist or its team, so they keep its name. Comments, such as the translation
    // attribution notice, are skipped too.
    val upstreamKeys =
        setOf(
            "account_menu_license",
            "classic_recommendations_desc",
            "classic_recommendations_desc_desktop",
            "credits_creator",
            "credits_license_desc",
            "equalizer_usage_warning",
            "support_prompt_message",
        )
    // Case-sensitive, because lowercase "metrolist" names real paths and files. Locale endings such as "Metrolistu"
    // stay valid since both names end in "list". Persian and Nepali spell the old name in their own scripts; the new
    // name has no established spelling there, so those get the Latin one.
    val oldName = Regex("Metrolist-KMP|MetroList|مترولیست|मेट्रोलिस्ट|Metrolist(?!Group)")

    // Upstream strings whose text is wrong for Jellyfin get the text from jellyfin-string-overrides.xml. Their
    // translations still describe YouTube, so locales drop them and fall back to the English override.
    val overridesFile = file("jellyfin-string-overrides.xml")
    val stringEntry = Regex("""^\s*<string name="([^"]+)"[^>]*>(.*)</string>\s*$""")
    val overrideLines = overridesFile.readLines().filter { "<string " in it }
    val overrides = overrideLines.mapNotNull { stringEntry.find(it) }.associate { it.groupValues[1] to it.groupValues[2] }
    check(overrides.size == overrideLines.size) { "Each override in ${overridesFile.name} must be a single-line <string>" }
    val baseCatalog = file("src/commonMain/composeResources/values/strings.xml")

    // Gradle does not fingerprint the filter below, so editing these rules must invalidate the copy explicitly.
    inputs.file("jellyfin-rebrand.gradle.kts")
    inputs.file(overridesFile)
    doFirst {
        val baseTexts =
            baseCatalog
                .readLines()
                .mapNotNull { stringEntry.find(it) }
                .associate { it.groupValues[1] to it.groupValues[2] }
        val stale = overrides.keys - baseTexts.keys
        if (stale.isNotEmpty()) {
            throw GradleException("${overridesFile.name} overrides strings upstream no longer has: ${stale.sorted().joinToString()}")
        }
        // An upstream text that gains or changes a format argument needs the override updated to match.
        val placeholder = Regex("""%(\d+\$)?[a-z]""")

        fun arguments(text: String) =
            placeholder
                .findAll(text)
                .map { it.value }
                .sorted()
                .toList()
        val mismatched = overrides.filter { (key, text) -> arguments(text) != arguments(baseTexts.getValue(key)) }.keys
        if (mismatched.isNotEmpty()) {
            val keys = mismatched.sorted().joinToString()
            throw GradleException("${overridesFile.name} has other format arguments than upstream for: $keys")
        }
    }
    from("src/commonMain/composeResources")
    filteringCharset = "UTF-8"
    filesMatching("values*/strings*.xml") {
        val catalog = name == "strings.xml"
        val base = catalog && path.startsWith("values/")
        filter { line ->
            val key = if (catalog) stringEntry.find(line)?.groupValues?.get(1) else null
            val override = key?.let(overrides::get)
            when {
                override != null && !base -> null
                override != null -> line.substringBefore(">") + ">" + override + "</string>"
                line.trimStart().startsWith("<!--") || upstreamKeys.any { "name=\"$it\"" in line } -> line
                else -> line.replace(oldName, "Finlist")
            }
        }
    }
    into(layout.buildDirectory.dir("generated/rebrandedComposeResources"))
}
