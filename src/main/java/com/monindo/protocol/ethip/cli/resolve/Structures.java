package com.monindo.protocol.ethip.cli.resolve;

import com.monindo.protocol.ethip.CipType;
import com.monindo.protocol.ethip.CipValue;
import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.TagName;
import com.monindo.protocol.ethip.client.logix.LogixClient;
import com.monindo.protocol.ethip.client.logix.LogixStructure;
import com.monindo.protocol.ethip.client.logix.TemplateMember;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletionException;
import java.util.stream.Collectors;

/**
 * Structures with their members by name. A member name is text of the device: in JSON it is a value of the field
 * {@code name}, never a key.
 */
public final class Structures {

    private Structures() {
    }

    /**
     * Decodes the structures of a tag value.
     *
     * @param logix the tag client
     * @param tag the tag that the value comes from
     * @param value the value
     * @return one structure for each element, or empty when the device does not give what the decoding needs
     */
    public static Optional<List<LogixStructure>> decode(LogixClient logix, TagName tag, CipValue.Structure value) {
        try {
            return Optional.of(logix.decodeStructures(tag, value).toCompletableFuture().join());
        } catch (CompletionException e) {
            if (e.getCause() instanceof EthipException || e.getCause() instanceof IllegalArgumentException) {
                return Optional.empty();
            }
            throw e;
        }
    }

    /** The content of a structure: the text of a string, or a list of {@code name} and {@code value}. */
    public static Object content(LogixStructure structure) {
        Optional<String> text = structure.asText();
        if (text.isPresent()) {
            return text.get();
        }
        List<Object> members = new ArrayList<>();
        for (String name : structure.memberNames()) {
            Map<String, Object> member = new LinkedHashMap<>();
            member.put("name", name);
            member.put("value", value(structure.get(name), type(structure, name)));
            members.add(member);
        }
        return members;
    }

    /** One line of table text. */
    public static String plain(LogixStructure structure) {
        return structure.asText().orElseGet(() -> structure.memberNames().stream()
                .map(name -> name + "=" + plain(value(structure.get(name), type(structure, name))))
                .collect(Collectors.joining(", ", structure.typeName() + "{", "}")));
    }

    private static String plain(Object value) {
        if (value instanceof List<?> list) {
            // Either the elements of an array or the members of a structure.
            return list.stream().map(Structures::plain).collect(Collectors.joining(", ", "[", "]"));
        }
        if (value instanceof Map<?, ?> member) {
            return member.get("name") + "=" + plain(member.get("value"));
        }
        return String.valueOf(value);
    }

    private static int type(LogixStructure structure, String name) {
        return structure.template().members().stream().filter(m -> m.name().equals(name))
                .mapToInt(TemplateMember::type).findFirst().orElse(0);
    }

    private static Object value(Object value, int type) {
        if (value instanceof LogixStructure nested) {
            return content(nested);
        }
        if (value instanceof List<?> list) {
            return list.stream().map(e -> value(e, type)).toList();
        }
        int code = type & 0x80FF;
        // A REAL shows the digits that 32 bits hold; a number that JSON cannot hold is text.
        if (value instanceof Double d) {
            double shown = code == CipType.REAL.code() ? Double.parseDouble(Float.toString(d.floatValue())) : d;
            return Double.isFinite(shown) ? (Object) shown : String.valueOf(shown);
        }
        if (value instanceof Long n && (code == CipType.ULINT.code() || code == CipType.LWORD.code())) {
            return new BigInteger(Long.toUnsignedString(n));
        }
        return value;
    }
}
