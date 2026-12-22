package com.monindo.protocol.ethip.cli.serve;

import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.CipType;
import com.monindo.protocol.ethip.CipValue;
import com.monindo.protocol.ethip.TagValue;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.resolve.Values;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/** The octets of values: from text, from a generator, and back to text. */
final class Signals {

    private Signals() {
    }

    /** The little-endian octets of the elements of a tag, from their texts. */
    static CipData encode(CipType type, int count, List<String> texts) {
        if (texts.size() != count) {
            throw new IllegalArgumentException("expected " + count + " value(s), got " + texts.size());
        }
        ByteBuffer b = ByteBuffer.allocate(type.size() * count).order(ByteOrder.LITTLE_ENDIAN);
        for (String t : texts) {
            try {
                put(b, type, Values.parse(t, type));
            } catch (CliException e) {
                throw new IllegalArgumentException("not a " + type + " value");
            }
        }
        return CipData.of(b.array());
    }

    private static void put(ByteBuffer b, CipType type, CipValue v) {
        long n = switch (v) {
            case CipValue.Bool x -> x.value() ? 1 : 0;
            case CipValue.Integral x -> x.value();
            case CipValue.Floating x -> type.size() == 4 ? Float.floatToRawIntBits((float) x.value())
                    : Double.doubleToRawLongBits(x.value());
            case CipValue.Structure x -> throw new IllegalArgumentException("a structure");
        };
        for (int i = 0; i < type.size(); i++) {
            b.put((byte) (n >>> (8 * i)));
        }
    }

    /** The value of a tag from its octets. */
    static TagValue decode(CipType type, CipData data) {
        ByteBuffer b = ByteBuffer.wrap(data.bytes()).order(ByteOrder.LITTLE_ENDIAN);
        List<CipValue> out = new ArrayList<>();
        while (b.remaining() >= type.size()) {
            out.add(switch (type) {
                case BOOL -> new CipValue.Bool(b.get() != 0);
                case REAL -> new CipValue.Floating(type, b.getFloat());
                case LREAL -> new CipValue.Floating(type, b.getDouble());
                case SINT -> new CipValue.Integral(type, b.get());
                case INT -> new CipValue.Integral(type, b.getShort());
                case DINT -> new CipValue.Integral(type, b.getInt());
                case LINT, ULINT, LWORD -> new CipValue.Integral(type, b.getLong());
                case USINT, BYTE -> new CipValue.Integral(type, Byte.toUnsignedInt(b.get()));
                case UINT, WORD -> new CipValue.Integral(type, Short.toUnsignedInt(b.getShort()));
                case UDINT, DWORD -> new CipValue.Integral(type, Integer.toUnsignedLong(b.getInt()));
            });
        }
        return new TagValue(out);
    }

    /** The value at step {@code n} of a generator, as text of the type. */
    static String generate(ServeConfig.Source.Generated g, CipType type, long n, RandomGenerator random) {
        double span = g.max() - g.min();
        double v = switch (g.generator()) {
            case SINE -> g.min() + span * (1 + Math.sin(2 * Math.PI * (n % g.steps()) / g.steps())) / 2;
            case RAMP -> g.min() + span * (n % g.steps()) / (g.steps() - 1);
            case RANDOM -> g.min() + span * random.nextDouble();
            case TOGGLE -> n % 2 == 0 ? g.min() : g.max();
        };
        return switch (type) {
            case REAL, LREAL -> Double.toString(v);
            case BOOL -> v >= (g.min() + g.max()) / 2 && span > 0 || v >= 1 ? "1" : "0";
            default -> Long.toString(Math.round(v));
        };
    }
}
