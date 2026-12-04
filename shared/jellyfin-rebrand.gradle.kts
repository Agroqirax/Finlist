// jellyfin-fork: shows the fork's name in every shared string catalog. The build renames a copy, so the sources
// stay identical to upstream and the locale catalogs that Weblate owns are never edited.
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
    // Gradle does not fingerprint the filter below, so editing these rules must invalidate the copy explicitly.
    inputs.file("jellyfin-rebrand.gradle.kts")
    from("src/commonMain/composeResources")
    filteringCharset = "UTF-8"
    filesMatching("values*/strings*.xml") {
        filter { line ->
            val keep = line.trimStart().startsWith("<!--") || upstreamKeys.any { "name=\"$it\"" in line }
            if (keep) line else line.replace(oldName, "Finlist")
        }
    }
    into(layout.buildDirectory.dir("generated/rebrandedComposeResources"))
}
