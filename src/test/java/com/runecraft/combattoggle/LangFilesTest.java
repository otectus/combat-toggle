package com.runecraft.combattoggle;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Keeps the translations honest.
 *
 * <p>A missing key renders as a raw {@code combattoggle.msg.whatever} in someone's chat, and a
 * translation with the wrong number of {@code %s} placeholders throws at format time — both are the
 * kind of thing that only shows up for the one player running that language. Checking it in CI is
 * far cheaper than finding out from a bug report.
 */
class LangFilesTest {

    private static final Path LANG_DIR = Path.of("src", "main", "resources", "assets", "combattoggle", "lang");
    private static final String BASE = "en_us";

    /** Matches {@code %s} and the indexed {@code %1$s} form Minecraft also accepts. */
    private static final Pattern PLACEHOLDER = Pattern.compile("%(\\d+\\$)?s");

    private static JsonObject load(String locale) throws IOException {
        Path file = LANG_DIR.resolve(locale + ".json");
        assertTrue(Files.isRegularFile(file), "missing lang file: " + file.toAbsolutePath());
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static int placeholders(String value) {
        Matcher m = PLACEHOLDER.matcher(value);
        int n = 0;
        while (m.find()) n++;
        return n;
    }

    @Test
    @DisplayName("en_us is valid JSON and non-trivial")
    void baseLocaleLoads() throws IOException {
        JsonObject base = load(BASE);
        assertTrue(base.size() > 50, "en_us should define every user-facing string; found " + base.size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"de_de", "fr_fr", "ru_ru", "zh_cn", "pt_br"})
    @DisplayName("every locale defines exactly the en_us key set")
    void localeHasSameKeys(String locale) throws IOException {
        Set<String> baseKeys = new TreeSet<>(load(BASE).keySet());
        Set<String> keys = new TreeSet<>(load(locale).keySet());

        Set<String> missing = new TreeSet<>(baseKeys);
        missing.removeAll(keys);
        Set<String> extra = new TreeSet<>(keys);
        extra.removeAll(baseKeys);

        assertEquals(Set.of(), missing, locale + " is missing keys");
        assertEquals(Set.of(), extra, locale + " has keys that do not exist in en_us");
    }

    @ParameterizedTest
    @ValueSource(strings = {"de_de", "fr_fr", "ru_ru", "zh_cn", "pt_br"})
    @DisplayName("every locale uses the same number of placeholders per key")
    void localeHasMatchingPlaceholders(String locale) throws IOException {
        JsonObject base = load(BASE);
        JsonObject other = load(locale);

        List<String> problems = new ArrayList<>();
        for (Map.Entry<String, com.google.gson.JsonElement> entry : base.entrySet()) {
            String key = entry.getKey();
            if (!other.has(key)) continue; // reported by the key-set test
            int expected = placeholders(entry.getValue().getAsString());
            int actual = placeholders(other.get(key).getAsString());
            if (expected != actual) {
                problems.add(key + ": en_us has " + expected + ", " + locale + " has " + actual);
            }
        }
        assertEquals(List.of(), problems, "placeholder count mismatch in " + locale);
    }

    @ParameterizedTest
    @ValueSource(strings = {BASE, "de_de", "fr_fr", "ru_ru", "zh_cn", "pt_br"})
    @DisplayName("no locale contains an empty translation")
    void noEmptyValues(String locale) throws IOException {
        JsonObject json = load(locale);
        List<String> empty = new ArrayList<>();
        for (Map.Entry<String, com.google.gson.JsonElement> entry : json.entrySet()) {
            if (entry.getValue().getAsString().isBlank()) empty.add(entry.getKey());
        }
        assertEquals(List.of(), empty, locale + " has blank values");
    }
}
