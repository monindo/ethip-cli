package com.monindo.protocol.ethip.cli.resolve;

import com.monindo.protocol.ethip.cli.Ascii;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.OptionalInt;

/** The names of the CIP classes that the command line accepts in a path. */
public final class ClassNames {

    private static final Map<String, Integer> NAMES = new LinkedHashMap<>();

    static {
        NAMES.put("identity", 0x01);
        NAMES.put("message-router", 0x02);
        NAMES.put("assembly", 0x04);
        NAMES.put("connection-manager", 0x06);
        NAMES.put("symbol", 0x6B);
        NAMES.put("template", 0x6C);
        NAMES.put("tcpip", 0xF5);
        NAMES.put("ethernet-link", 0xF6);
    }

    private ClassNames() {
    }

    /** The class id of a name, a decimal number or a {@code 0x} number. */
    public static OptionalInt id(String text) {
        Integer named = NAMES.get(Ascii.lower(text));
        if (named != null) {
            return OptionalInt.of(named);
        }
        return number(text, 0xFFFF);
    }

    /** A decimal or {@code 0x} number from 0 to {@code max}. */
    public static OptionalInt number(String text, int max) {
        boolean hex = text.startsWith("0x") || text.startsWith("0X");
        String digits = hex ? text.substring(2) : text;
        if (digits.isEmpty() || digits.length() > 9 || !digits.chars()
                .allMatch(c -> Character.digit(c, hex ? 16 : 10) >= 0 && c < 128)) {
            return OptionalInt.empty();
        }
        int n = Integer.parseInt(digits, hex ? 16 : 10);
        return n <= max ? OptionalInt.of(n) : OptionalInt.empty();
    }

    /** The name of a class id, or its hexadecimal form. */
    public static String name(long id) {
        return NAMES.entrySet().stream().filter(e -> e.getValue() == id).map(Map.Entry::getKey).findFirst()
                .orElse("0x" + Long.toHexString(id));
    }
}
