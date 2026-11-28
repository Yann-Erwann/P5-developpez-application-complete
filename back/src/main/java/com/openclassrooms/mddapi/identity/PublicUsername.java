package com.openclassrooms.mddapi.identity;

import java.util.regex.Pattern;

public final class PublicUsername {
    private static final Pattern DIRECTION_CONTROLS = Pattern.compile(
            "[\\x{061C}\\x{200E}\\x{200F}\\x{202A}-\\x{202E}\\x{2066}-\\x{206F}]");

    private PublicUsername() {}

    public static boolean hasDirectionControls(String username) {
        return DIRECTION_CONTROLS.matcher(username).find();
    }

    public static String forDisplay(String username) {
        return DIRECTION_CONTROLS.matcher(username).replaceAll("�");
    }
}
