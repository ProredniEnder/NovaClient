package dev.nova.client.module;

public enum Category {
	RENDER("Render"),
	COMBAT("Combat"),
	MOVEMENT("Movement"),
	PLAYER("Player"),
	BASEFINDING("Base Finding"),
	MISC("Misc");

	private final String displayName;

	Category(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
