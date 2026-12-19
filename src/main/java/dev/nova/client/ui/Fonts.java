package dev.nova.client.ui;

/** Registar gladkih pisav Nova (Nunito za UI, Crimson Text italic za naslove). */
public final class Fonts {
	private Fonts() {
	}

	/** Osnovno besedilo (9.4px em, Nunito SemiBold). */
	public static final NovaFont BODY = new NovaFont("font_regular", 9.4f);
	/** Poudarjeno besedilo (9.4px em, Nunito ExtraBold). */
	public static final NovaFont BOLD = new NovaFont("font_semibold", 9.4f);
	/** Imena modulov (10.8px em, Nunito ExtraBold). */
	public static final NovaFont MODULE_NAME = new NovaFont("font_semibold", 10.8f);
	/** Naslovi strani — poševni serif (Crimson Text Italic 20px). */
	public static final NovaFont TITLE_ITALIC = new NovaFont("font_title_italic", 20.0f);
	/** Naslovi strani — krepki poševni serif (Crimson Text Bold Italic 20px). */
	public static final NovaFont TITLE_BOLD_ITALIC = new NovaFont("font_title_bolditalic", 20.0f);
	/** Oznake v sidebaru (10.2px em, Nunito SemiBold). */
	public static final NovaFont NAV = new NovaFont("font_regular", 9.8f);
	/** Drobne oznake (7.6px em, Nunito SemiBold). */
	public static final NovaFont SMALL = new NovaFont("font_regular", 7.6f);
	/** Drobne poudarjene oznake (7.6px em, Nunito ExtraBold). */
	public static final NovaFont SMALL_BOLD = new NovaFont("font_semibold", 7.6f);
	/** Srednji poudarjeni napisi (11px em, Nunito ExtraBold). */
	public static final NovaFont MEDIUM_BOLD = new NovaFont("font_semibold", 11.0f);
	/** Srednji navadni napisi (11px em, Nunito SemiBold). */
	public static final NovaFont MEDIUM = new NovaFont("font_regular", 11.0f);
	/** Veliki home / loading naslovi (46px em, Crimson Text Bold Italic). */
	public static final NovaFont HERO_TITLE = new NovaFont("font_title_bolditalic", 46.0f);
	/** Veliki home / loading naslovi (46px em, Crimson Text Italic). */
	public static final NovaFont HERO_TITLE_LIGHT = new NovaFont("font_title_italic", 46.0f);
	/** Veliki UI napisi (30px em, Nunito SemiBold). */
	public static final NovaFont HERO_BOLD = new NovaFont("font_semibold", 30.0f);
	/** Razširjene majhne oznake (13px em, Nunito SemiBold). */
	public static final NovaFont LABEL = new NovaFont("font_semibold", 12.5f);
	/** Drobno besedilo za Home / Loading (10.5px em, Nunito SemiBold). */
	public static final NovaFont UI_TINY = new NovaFont("font_regular", 10.5f);
	/** Drobne poudarjene oznake za Home / Loading (11.5px em, Nunito SemiBold). */
	public static final NovaFont UI_SMALL = new NovaFont("font_semibold", 11.5f);
	/** Besedilo odstavek za Home / Loading (14px em, Nunito SemiBold). */
	public static final NovaFont UI_BODY = new NovaFont("font_regular", 14.0f);
	/** Gumbi in imena za Home / Loading (15px em, Nunito SemiBold). */
	public static final NovaFont UI_LABEL = new NovaFont("font_semibold", 15.0f);
}
