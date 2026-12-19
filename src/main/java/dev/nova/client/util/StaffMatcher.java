package dev.nova.client.util;

import java.util.regex.Pattern;

/**
 * Matches staff rank tags in text coming from the tab list, e.g. "[MOD] Alex",
 * "Admin | Steve", "SrMod", "Senior Mod", "Helper", "Owner", "Manager", "Developer" ...
 * The keyword must be a whole word (neither alphanumeric nor underscore next to it),
 * so ordinary player names like "Modderman" or "The_Mod" are not flagged.
 */
public final class StaffMatcher {
	private static final Pattern PATTERN = Pattern.compile(
		"(?i)(?<![a-z0-9_])(staff|moderator|senior[\\s._-]?mod(?:erator)?|sr\\.?[\\s._-]?mod(?:erator)?|srmod|smod|mod"
			+ "|admin(?:istrator)?|senior[\\s._-]?admin|sr\\.?[\\s._-]?admin|sradmin"
			+ "|co-?owner|owner|helper|manager|developer|dev|support|builder|curator"
			+ "|trial(?:[\\s._-]?mod(?:erator)?)?|watchdog)(?![a-z0-9_])");

	private StaffMatcher() {
	}

	public static boolean matches(String text) {
		return text != null && !text.isEmpty() && PATTERN.matcher(text).find();
	}
}
