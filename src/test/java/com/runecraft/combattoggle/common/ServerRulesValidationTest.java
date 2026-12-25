package com.runecraft.combattoggle.common;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Config validation. Every one of these used to be discovered at runtime by the players rather than
 * at load time by the operator — a 20-character team name throws inside vanilla's scoreboard, and a
 * surrogate-pair emoji renders as tofu on every nameplate on the server.
 */
class ServerRulesValidationTest {

    // ----- team names

    @Test
    @DisplayName("a valid team name is passed through untouched")
    void validTeamName() {
        assertEquals("ct_combat", ServerRules.sanitizeTeamName("ct_combat", "fallback", "combatTeamName"));
        assertEquals("a", ServerRules.sanitizeTeamName("a", "fallback", "combatTeamName"));
        assertEquals("0123456789abcdef", ServerRules.sanitizeTeamName("0123456789abcdef", "fallback", "combatTeamName"),
                "16 characters is exactly the vanilla limit and must be allowed");
    }

    @Test
    @DisplayName("team names over the 16-character scoreboard limit fall back")
    void tooLongTeamName() {
        assertEquals("fallback",
                ServerRules.sanitizeTeamName("0123456789abcdefg", "fallback", "combatTeamName"));
    }

    @Test
    @DisplayName("team names containing whitespace fall back")
    void whitespaceTeamName() {
        assertEquals("fallback", ServerRules.sanitizeTeamName("ct combat", "fallback", "combatTeamName"));
        assertEquals("fallback", ServerRules.sanitizeTeamName("ct\tcombat", "fallback", "combatTeamName"));
    }

    @Test
    @DisplayName("empty and null team names fall back")
    void emptyTeamName() {
        assertEquals("fallback", ServerRules.sanitizeTeamName("", "fallback", "combatTeamName"));
        assertEquals("fallback", ServerRules.sanitizeTeamName(null, "fallback", "combatTeamName"));
    }

    // ----- emoji prefixes

    @Test
    @DisplayName("BMP prefixes are accepted, including the shipped defaults")
    void validEmoji() {
        assertEquals("⚔ ", ServerRules.sanitizeEmoji("⚔ ", "fb", "combatEmoji"));
        assertEquals("☕ ", ServerRules.sanitizeEmoji("☕ ", "fb", "peaceEmoji"));
        assertEquals("[PVP] ", ServerRules.sanitizeEmoji("[PVP] ", "fb", "combatEmoji"));
    }

    @Test
    @DisplayName("non-BMP emoji fall back, because Minecraft's font cannot render them")
    void surrogatePairEmoji() {
        // U+1F5E1 DAGGER — a surrogate pair, and pure tofu in-game.
        assertEquals("fb", ServerRules.sanitizeEmoji("🗡 ", "fb", "combatEmoji"));
    }

    @Test
    @DisplayName("over-long prefixes fall back rather than stretching every nameplate")
    void tooLongEmoji() {
        assertEquals("fb", ServerRules.sanitizeEmoji("123456789", "fb", "combatEmoji"));
        assertEquals("12345678", ServerRules.sanitizeEmoji("12345678", "fb", "combatEmoji"),
                "8 characters is the documented cap and must be allowed");
    }

    // ----- download URL

    @Test
    @DisplayName("only http(s) links are offered as clickable chat components")
    void urlScheme() {
        String curseforge = "https://www.curseforge.com/minecraft/mc-mods/combat-toggle";
        assertEquals(curseforge, ServerRules.sanitizeUrl(curseforge));
        assertEquals("http://example.com/x", ServerRules.sanitizeUrl("http://example.com/x"));
        assertEquals(curseforge, ServerRules.sanitizeUrl("  " + curseforge + "  "));
    }

    @Test
    @DisplayName("a blank or non-http URL disables the link instead of shipping a broken one")
    void rejectedUrls() {
        assertEquals("", ServerRules.sanitizeUrl(""));
        assertEquals("", ServerRules.sanitizeUrl(null));
        assertEquals("", ServerRules.sanitizeUrl("   "));
        assertEquals("", ServerRules.sanitizeUrl("ftp://example.com"));
        assertEquals("", ServerRules.sanitizeUrl("javascript:alert(1)"));
        assertEquals("", ServerRules.sanitizeUrl("example.com"));
    }
}
