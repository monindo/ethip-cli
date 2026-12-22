package com.monindo.protocol.ethip.cli.resolve;

import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.CipType;
import com.monindo.protocol.ethip.CipValue;
import com.monindo.protocol.ethip.TagValue;
import com.monindo.protocol.ethip.cli.Ascii;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.output.Text;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Values: from the text of the command line, and to JSON and table text. */
public final class Values {

    private Values() {
    }

    /** The data type of a name, for example {@code DINT}. */
    public static CipType type(String name) {
        for (CipType t : CipType.values()) {
            if (Ascii.equalsIgnoreCase(t.name(), name)) {
                return t;
            }
        }
        throw new CliException(ExitCode.USAGE, "unknown data type '" + Text.oneLine(name) + "': use one of "
                + java.util.Arrays.stream(CipType.values()).map(Enum::name).collect(Collectors.joining(", ")));
    }

    /** The type of the first element, empty for a structure. */
    public static java.util.Optional<CipType> typeOf(TagValue value) {
        return switch (value.elements().get(0)) {
            case CipValue.Bool b -> java.util.Optional.of(CipType.BOOL);
            case CipValue.Integral i -> java.util.Optional.of(i.type());
            case CipValue.Floating f -> java.util.Optional.of(f.type());
            case CipValue.Structure s -> java.util.Optional.empty();
        };
    }

    /** Reads one value of a type. */
    public static CipValue parse(String text, CipType type) {
        try {
            return switch (type) {
                case BOOL -> new CipValue.Bool(bool(text));
                case REAL, LREAL -> {
                    double d = Double.parseDouble(text);
                    if (!Double.isFinite(d) || type == CipType.REAL && !Float.isFinite((float) d)) {
                        throw new NumberFormatException();
                    }
                    yield new CipValue.Floating(type, d);
                }
                default -> new CipValue.Integral(type, integer(text, type));
            };
        } catch (IllegalArgumentException e) {
            throw new CliException(ExitCode.USAGE, "'" + Text.oneLine(text) + "' is not a " + type + " value");
        }
    }

    private static boolean bool(String text) {
        return switch (Ascii.lower(text)) {
            case "1", "true", "on" -> true;
            case "0", "false", "off" -> false;
            default -> throw new IllegalArgumentException();
        };
    }

    private static long integer(String text, CipType type) {
        boolean hex = text.startsWith("0x") || text.startsWith("0X");
        long v = hex ? Long.parseUnsignedLong(text.substring(2), 16)
                : type == CipType.ULINT || type == CipType.LWORD ? Long.parseUnsignedLong(text)
                        : Long.parseLong(text);
        return v;
    }

    /** The JSON form of one element: a boolean, a number, or for a structure its handle and octets. */
    public static Object json(CipValue value) {
        return switch (value) {
            case CipValue.Bool b -> b.value();
            case CipValue.Integral i -> i.type() == CipType.ULINT || i.type() == CipType.LWORD
                    ? (Object) new java.math.BigInteger(Long.toUnsignedString(i.value())) : (Object) i.value();
            case CipValue.Floating f -> {
                double d = f.type() == CipType.REAL ? Double.parseDouble(Float.toString((float) f.value())) : f.value();
                yield Double.isFinite(d) ? (Object) d : String.valueOf(d);
            }
            case CipValue.Structure s -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("structureHandle", s.handle());
                m.put("hex", s.data().hex());
                yield m;
            }
        };
    }

    /** The JSON form of a value: one element, or a list. */
    public static Object json(TagValue value) {
        if (value.elements().size() == 1) {
            return json(value.elements().get(0));
        }
        List<Object> out = new ArrayList<>();
        value.elements().forEach(v -> out.add(json(v)));
        return out;
    }

    /** A value as one line of table text. */
    public static String plain(TagValue value) {
        return value.elements().stream().map(v -> v instanceof CipValue.Structure s ? "struct " + s.data().hex()
                : String.valueOf(json(v))).collect(Collectors.joining(" "));
    }

    /** Raw octets from hexadecimal text; spaces and colons are ignored. */
    public static CipData hex(String text) {
        String t = text.replace(" ", "").replace(":", "");
        try {
            return CipData.of(HexFormat.of().parseHex(t));
        } catch (IllegalArgumentException e) {
            throw new CliException(ExitCode.USAGE, "'" + Text.oneLine(text) + "' is not hexadecimal text");
        }
    }
}
