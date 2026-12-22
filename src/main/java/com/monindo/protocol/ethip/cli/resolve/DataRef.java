package com.monindo.protocol.ethip.cli.resolve;

import com.monindo.protocol.ethip.AttributeId;
import com.monindo.protocol.ethip.CipPath;
import com.monindo.protocol.ethip.ClassId;
import com.monindo.protocol.ethip.InstanceId;
import com.monindo.protocol.ethip.TagName;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.output.Text;
import com.monindo.protocol.ethip.client.pccc.DataAddress;
import java.util.OptionalInt;
import java.util.regex.Pattern;

/** What a command reads or writes: a tag, a CIP path, or a PCCC address. */
public sealed interface DataRef {

    /** A Logix tag. */
    record Tag(TagName name) implements DataRef {
        @Override
        public String toString() {
            return name.value();
        }
    }

    /** A class, an instance and, optionally, an attribute. */
    record Attribute(int classId, long instance, OptionalInt attribute) implements DataRef {
        /** The request path. */
        public CipPath path() {
            return attribute.isPresent()
                    ? CipPath.of(new ClassId(classId), new InstanceId(instance), new AttributeId(attribute.getAsInt()))
                    : CipPath.of(new ClassId(classId), new InstanceId(instance));
        }

        @Override
        public String toString() {
            return ClassNames.name(classId) + "/" + instance
                    + (attribute.isPresent() ? "/" + attribute.getAsInt() : "");
        }
    }

    /** A data file element of an SLC 500, MicroLogix or PLC-5 controller. */
    record Pccc(DataAddress address) implements DataRef {
        @Override
        public String toString() {
            return address.toString();
        }
    }

    /** A PCCC address has a file letter, a file number and an element: {@code N7:0}. */
    Pattern PCCC = Pattern.compile("(?:N|F|B|L|ST)[0-9]{1,3}:[0-9]{1,4}(?:/[0-9]{1,2})?");

    /**
     * Reads a data name. A name with {@code /} is a CIP path, a file letter and number with {@code :} is a PCCC
     * address, and anything else is a tag name.
     */
    static DataRef parse(String text) {
        try {
            if (PCCC.matcher(text).matches()) {
                return new Pccc(DataAddress.parse(text));
            }
            if (text.indexOf('/') >= 0) {
                return path(text);
            }
            TagName name = new TagName(text);
            name.segments();
            return new Tag(name);
        } catch (IllegalArgumentException e) {
            throw bad(text, e.getMessage());
        }
    }

    /** Reads a {@code class/instance[/attribute]} path. */
    static Attribute path(String text) {
        String[] p = text.split("/", -1);
        if (p.length < 2 || p.length > 3) {
            throw bad(text, "a path is class/instance or class/instance/attribute");
        }
        OptionalInt cls = ClassNames.id(p[0]);
        OptionalInt instance = ClassNames.number(p[1], Integer.MAX_VALUE);
        OptionalInt attribute = p.length == 3 ? ClassNames.number(p[2], 0xFFFF) : OptionalInt.empty();
        if (cls.isEmpty() || instance.isEmpty() || p.length == 3 && attribute.isEmpty()) {
            throw bad(text, "a part is not a class name or a number");
        }
        return new Attribute(cls.getAsInt(), instance.getAsInt(), attribute);
    }

    private static CliException bad(String text, String why) {
        return new CliException(ExitCode.USAGE, "'" + Text.oneLine(text) + "': " + Text.oneLine(why));
    }
}
