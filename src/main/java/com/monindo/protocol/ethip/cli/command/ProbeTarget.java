package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.AttributeId;
import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.CipException;
import com.monindo.protocol.ethip.CipType;
import com.monindo.protocol.ethip.CipValue;
import com.monindo.protocol.ethip.ClassId;
import com.monindo.protocol.ethip.InstanceId;
import com.monindo.protocol.ethip.TagName;
import com.monindo.protocol.ethip.TagValue;
import com.monindo.protocol.ethip.cli.Ascii;
import com.monindo.protocol.ethip.cli.resolve.DataRef;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.resolve.Values;
import com.monindo.protocol.ethip.client.EthipClient;
import com.monindo.protocol.ethip.client.logix.LogixClient;
import com.monindo.protocol.ethip.client.logix.LogixStructure;
import com.monindo.protocol.ethip.client.logix.StructureTags;
import com.monindo.protocol.ethip.client.logix.SymbolInstance;
import com.monindo.protocol.ethip.client.logix.TagInfo;
import com.monindo.protocol.ethip.client.pccc.DataAddress;
import com.monindo.protocol.ethip.client.pccc.FileType;
import com.monindo.protocol.ethip.client.pccc.PcccClient;
import com.monindo.protocol.ethip.client.pccc.PcccException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * One target of {@code ethip probe-write}, and the ways to write it. Each way knows the state now, the test value and
 * how to write both.
 */
final class ProbeTarget {

    /** Elements of an array that the test changes. */
    private static final int ELEMENTS = 10;
    /** More octets than one unconnected message holds: the write goes in fragments. */
    private static final int LONG_VALUE = 1_000;

    /**
     * What the device holds, in parts that the run compares one by one: the elements of a value, or the octets of a
     * structure.
     *
     * @param json the form of the report and of the audit trail
     * @param parts the parts
     */
    record State(Object json, List<?> parts) {

        static State of(TagValue v) {
            return v.elements().get(0) instanceof CipValue.Structure s
                    ? new State(Values.json(v), octets(s.data())) : new State(Values.json(v), v.elements());
        }

        static State of(CipData d) {
            return new State(d.hex(), octets(d));
        }

        static State of(List<String> strings) {
            return new State(strings.size() == 1 ? strings.get(0) : strings, strings);
        }

        private static List<Byte> octets(CipData d) {
            List<Byte> out = new ArrayList<>();
            for (byte b : d.bytes()) {
                out.add(b);
            }
            return out;
        }

        boolean same(State other) {
            return parts.equals(other.parts);
        }

        /**
         * Whether each part is the one of {@code before} or of {@code test}: a write in fragments can stop in the
         * middle. Any other part comes from a program or a person.
         */
        boolean madeOf(State before, State test) {
            if (parts.size() != before.parts.size() || parts.size() != test.parts.size()) {
                return false;
            }
            for (int i = 0; i < parts.size(); i++) {
                if (!parts.get(i).equals(before.parts.get(i)) && !parts.get(i).equals(test.parts.get(i))) {
                    return false;
                }
            }
            return true;
        }
    }

    /**
     * One way to write a target.
     *
     * @param name the check
     * @param target what the audit trail names
     * @param service the service of the audit trail
     * @param before the state that the restore puts back
     * @param test the state that the write must give; equal to {@code before} when the value does not move
     * @param sent what the write sends, in the form of the audit trail
     * @param refusal whether the device must refuse the write
     * @param read reads the state now
     * @param write sends the test value
     * @param restore puts the state back
     */
    record Way(String name, String target, String service, State before, State test, Object sent, boolean refusal,
            Supplier<State> read, Runnable write, Runnable restore) {
    }

    /** The ways of one target, and what cannot run. */
    record Plan(String target, Supplier<State> read, State now, List<Way> ways, List<String[]> skipped) {

        void skip(String name, String reason) {
            skipped.add(new String[] {name + " " + target, reason});
        }
    }

    private ProbeTarget() {
    }

    // ---- tags

    /** The ways of a tag. The first read gives the state that every restore puts back. */
    static Plan tag(LogixClient logix, DataRef.Tag tag) {
        TagName name = tag.name();
        TagValue now = BaseCommand.await(logix.readTag(name, 1));
        Optional<TagInfo> info = info(logix, name);
        if (now.elements().get(0) instanceof CipValue.Structure) {
            return structure(logix, name, now, info);
        }
        CipType type = Values.typeOf(now).orElseThrow();
        int count = info.filter(i -> i.dimensions() == 1).isPresent() ? count(logix, name, ELEMENTS) : 1;
        TagValue before = count == 1 ? now : BaseCommand.await(logix.readTag(name, count));
        Plan plan = plan(name.value(), () -> State.of(BaseCommand.await(logix.readTag(name, count))),
                State.of(before));
        Optional<TagValue> test = next(before, false);
        if (test.isEmpty()) {
            plan.skip("write", "no test value differs from the value now");
            return plan;
        }
        Consumer<TagValue> write = v -> BaseCommand.await(logix.writeTag(name, v));
        plan.ways().add(way("write", plan, before, test.get(), write, write));
        if (info.isPresent()) {
            SymbolInstance instance = SymbolInstance.of(info.get().instanceId());
            plan.ways().add(way("write-by-instance", plan, before, test.get(),
                    v -> BaseCommand.await(logix.writeTag(instance, v)), write));
        } else {
            plan.skip("write-by-instance", "the tag list does not have this name");
        }
        if (count == 1) {
            readModifyWrite(logix, name, type, before, plan, write);
            wrongType(logix, name, before, plan, write);
        }
        if (info.filter(i -> i.dimensions() == 1).isPresent()) {
            fragments(logix, name, type, plan);
        }
        return plan;
    }

    private static Plan plan(String target, Supplier<State> read, State now) {
        return new Plan(target, read, now, new ArrayList<>(), new ArrayList<>());
    }

    private static Way way(String name, Plan plan, TagValue before, TagValue test, Consumer<TagValue> write,
            Consumer<TagValue> restore) {
        return new Way(name, plan.target(), "write", State.of(before), State.of(test), Values.json(test), false,
                plan.read(), () -> write.accept(test), () -> restore.accept(before));
    }

    /** The entry of the tag list, when the device gives a list that has the name. */
    private static Optional<TagInfo> info(LogixClient logix, TagName name) {
        try {
            return BaseCommand.await(logix.listTags(StructureTags.ALL)).stream()
                    .filter(i -> Ascii.equalsIgnoreCase(i.name(), name.value())).findFirst();
        } catch (com.monindo.protocol.ethip.EthipException e) {
            return Optional.empty();
        }
    }

    /** The largest number of elements up to a limit that the device gives: it does not tell the size of an array. */
    private static int count(LogixClient logix, TagName name, int limit) {
        for (int n = limit; n > 1; n--) {
            if (readable(logix, name, n)) {
                return n;
            }
        }
        return 1;
    }

    private static boolean readable(LogixClient logix, TagName name, int count) {
        try {
            return BaseCommand.await(logix.readTag(name, count)).elements().size() == count;
        } catch (CipException e) {
            return false;
        }
    }

    private static void readModifyWrite(LogixClient logix, TagName name, CipType type, TagValue before, Plan plan,
            Consumer<TagValue> write) {
        if (!(before.elements().get(0) instanceof CipValue.Integral i)) {
            plan.skip("read-modify-write", "the tag is not an integer");
            return;
        }
        TagValue test = TagValue.of(type, i.value() ^ 1);
        long set = ~i.value() & 1;
        // The controller clears the bits of the second mask after it sets those of the first one.
        long keep = set == 1 ? -1L : ~1L;
        plan.ways().add(way("read-modify-write", plan, before, test,
                v -> BaseCommand.await(logix.readModifyWrite(name, type, set, keep)), write));
    }

    /** The octets of the value now with another type of the same size: a device that accepts them holds them already. */
    private static void wrongType(LogixClient logix, TagName name, TagValue before, Plan plan,
            Consumer<TagValue> write) {
        Optional<TagValue> other = sameOctets(before.elements().get(0)).map(TagValue::of);
        if (other.isEmpty()) {
            plan.skip("wrong-type", "no other type holds these octets");
            return;
        }
        String sent = Values.typeOf(other.get()).orElseThrow() + " " + Values.plain(other.get());
        plan.ways().add(new Way("wrong-type", plan.target(), "write", State.of(before), State.of(before), sent, true,
                plan.read(), () -> BaseCommand.await(logix.writeTag(name, other.get())),
                () -> write.accept(before)));
    }

    /**
     * The same octets with another type. An integer keeps its number too, so that a device that converts it stores the
     * same value: one that stored another number could not be read any more.
     */
    private static Optional<CipValue> sameOctets(CipValue value) {
        return switch (value) {
            case CipValue.Floating f when f.type() == CipType.REAL -> Optional.of(
                    new CipValue.Integral(CipType.DINT, Float.floatToRawIntBits((float) f.value())));
            case CipValue.Floating f -> Optional.of(
                    new CipValue.Integral(CipType.LINT, Double.doubleToRawLongBits(f.value())));
            case CipValue.Integral i when i.value() >= 0 && i.value() <= Long.MAX_VALUE >>> 64 - i.type().size() * 8 ->
                    Optional.of(new CipValue.Integral(switch (i.type()) {
                        case SINT -> CipType.USINT;
                        case INT -> CipType.UINT;
                        case DINT -> CipType.UDINT;
                        case LINT -> CipType.ULINT;
                        case USINT, BYTE -> CipType.SINT;
                        case UINT, WORD -> CipType.INT;
                        case UDINT, DWORD -> CipType.DINT;
                        default -> CipType.LINT;
                    }, i.value()));
            default -> Optional.empty();
        };
    }

    private static void fragments(LogixClient logix, TagName name, CipType type, Plan plan) {
        int count = LONG_VALUE / type.size();
        if (!readable(logix, name, count)) {
            plan.skip("write-fragments", "the array has fewer than " + LONG_VALUE + " octets");
            return;
        }
        TagValue before = BaseCommand.await(logix.readTag(name, count));
        Optional<TagValue> test = next(before, false);
        if (test.isEmpty()) {
            plan.skip("write-fragments", "no test value differs from the value now");
            return;
        }
        Supplier<State> read = () -> State.of(BaseCommand.await(logix.readTag(name, count)));
        plan.ways().add(new Way("write-fragments", plan.target(), "write", State.of(before), State.of(test.get()),
                Values.json(test.get()), false, read, () -> BaseCommand.await(logix.writeTag(name, test.get())),
                () -> BaseCommand.await(logix.writeTag(name, before))));
    }

    private static Plan structure(LogixClient logix, TagName name, TagValue now, Optional<TagInfo> info) {
        CipValue.Structure before = (CipValue.Structure) now.elements().get(0);
        Plan plan = plan(name.value(), () -> State.of(BaseCommand.await(logix.readTag(name, 1))), State.of(now));
        Optional<LogixStructure> test = com.monindo.protocol.ethip.cli.resolve.Structures.decode(logix, name, before)
                .flatMap(l -> changed(l.get(0)));
        if (test.isEmpty()) {
            plan.skip("write-structure", "no member that the test can change");
            return plan;
        }
        TagValue value = TagValue.of(test.get().value());
        Consumer<TagValue> restore = v -> BaseCommand.await(logix.writeStructures(name, before, 1));
        plan.ways().add(way("write-structure", plan, now, value,
                v -> BaseCommand.await(logix.writeStructure(name, test.get())), restore));
        plan.ways().add(way("write-structure-octets", plan, now, value,
                v -> BaseCommand.await(logix.writeStructures(name, test.get().value(), 1)), restore));
        if (info.isPresent()) {
            SymbolInstance instance = SymbolInstance.of(info.get().instanceId());
            plan.ways().add(way("write-structure-by-instance", plan, now, value,
                    v -> BaseCommand.await(logix.writeStructures(instance, test.get().value(), 1)), restore));
        } else {
            plan.skip("write-structure-by-instance", "the tag list does not have this name");
        }
        return plan;
    }

    /** The structure with one member changed: the length of a string, else the first number or BOOL. */
    private static Optional<LogixStructure> changed(LogixStructure s) {
        for (String member : s.memberNames()) {
            Object value = s.get(member);
            List<Object> candidates = switch (value) {
                case Boolean b -> List.of(!b);
                case Long n when s.asText().isPresent() -> List.of(n > 0 ? n - 1 : n + 1);
                case Long n -> List.of(n + 1, n - 1);
                case Double d when Double.isFinite(d) -> List.of(d + 1);
                default -> List.of();
            };
            for (Object c : candidates) {
                try {
                    LogixStructure next = s.with(member, c);
                    if (!next.value().equals(s.value())) {
                        return Optional.of(next);
                    }
                } catch (IllegalArgumentException e) {
                    // The value does not fit the member: the next candidate.
                }
            }
        }
        return Optional.empty();
    }

    // ---- test values

    /** A value whose elements all differ from {@code before}, or empty when one element has none. */
    static Optional<TagValue> next(TagValue before, boolean bits) {
        List<CipValue> out = new ArrayList<>();
        for (CipValue v : before.elements()) {
            Optional<CipValue> n = next(v, bits);
            if (n.isEmpty()) {
                return Optional.empty();
            }
            out.add(n.get());
        }
        return Optional.of(new TagValue(out));
    }

    private static Optional<CipValue> next(CipValue value, boolean bits) {
        return switch (value) {
            case CipValue.Bool b -> Optional.of(new CipValue.Bool(!b.value()));
            case CipValue.Integral i -> Optional.of(new CipValue.Integral(i.type(), next(i, bits)));
            case CipValue.Floating f -> {
                double n = f.value() + 1;
                boolean single = f.type() == CipType.REAL;
                boolean moves = single ? (float) n > (float) f.value() && Float.isFinite((float) n)
                        : n > f.value() && Double.isFinite(n);
                // As the device holds it: a REAL has 32 bits.
                yield moves ? Optional.of(new CipValue.Floating(f.type(), single ? (float) n : n)) : Optional.empty();
            }
            case CipValue.Structure s -> Optional.empty();
        };
    }

    private static long next(CipValue.Integral i, boolean bits) {
        int size = i.type().size() * 8;
        return switch (i.type()) {
            case BYTE, WORD, DWORD, LWORD -> i.value() ^ 1;
            case SINT, INT, DINT, LINT -> i.value() == Long.MAX_VALUE >>> 64 - size ? i.value() - 1 : i.value() + 1;
            // The largest ULINT is -1 here.
            default -> bits ? i.value() ^ 1 : i.value() == -1L >>> 64 - size ? i.value() - 1 : i.value() + 1;
        };
    }

    private static String next(String text) {
        if (text.isEmpty()) {
            return "*";
        }
        char last = text.charAt(text.length() - 1);
        return text.substring(0, text.length() - 1) + (last == '*' ? '+' : '*');
    }

    // ---- PCCC

    /** The ways of a data file address, with the commands of one family of controllers. */
    static Plan pccc(PcccClient pccc, DataAddress address, boolean plc5) {
        String target = address.toString();
        if (address.type() == FileType.STRING) {
            Supplier<List<String>> read = () -> BaseCommand.await(plc5 ? pccc.readPlc5TypedStrings(address, 1)
                    : pccc.readStrings(address, 1));
            Consumer<List<String>> write = v -> BaseCommand.await(plc5 ? pccc.writePlc5TypedStrings(address, v)
                    : pccc.writeStrings(address, v));
            List<String> before = read.get();
            List<String> test = List.of(next(before.get(0)));
            Plan plan = plan(target, () -> State.of(read.get()), State.of(before));
            plan.ways().add(new Way(plc5 ? "plc5-write-strings" : "pccc-write-strings", target, "write",
                    State.of(before), State.of(test), test.get(0), false, plan.read(), () -> write.accept(test),
                    () -> write.accept(before)));
            return plan;
        }
        boolean bits = address.type() == FileType.BINARY;
        if (!plc5) {
            return numbers(target, "pccc-write", bits, () -> BaseCommand.await(pccc.read(address, 1)),
                    v -> BaseCommand.await(pccc.write(address, v)));
        }
        Supplier<Plan> typed = () -> numbers(target, "plc5-write-typed", bits,
                () -> BaseCommand.await(pccc.readPlc5Typed(address)),
                v -> BaseCommand.await(pccc.writePlc5Typed(address, v.elements().get(0))));
        if (address.type() != FileType.INTEGER && !bits) {
            Plan plan = typed.get();
            plan.skip("plc5-write-words", "one element has more than one word");
            return plan;
        }
        return either("plc5-write-typed", typed, "plc5-write-words", () -> numbers(target, "plc5-write-words", bits,
                () -> BaseCommand.await(pccc.readPlc5Words(address, 1)),
                v -> BaseCommand.await(pccc.writePlc5Words(address, v))));
    }

    /** The ways of two families of commands. A controller can have only one of them. */
    private static Plan either(String first, Supplier<Plan> a, String second, Supplier<Plan> b) {
        Plan plan;
        try {
            plan = a.get();
        } catch (PcccException e) {
            plan = b.get();
            plan.skip(first, ProbeRun.reason(e));
            return plan;
        }
        try {
            plan.ways().addAll(b.get().ways());
        } catch (PcccException e) {
            plan.skip(second, ProbeRun.reason(e));
        }
        return plan;
    }

    private static Plan numbers(String target, String name, boolean bits, Supplier<TagValue> read,
            Consumer<TagValue> write) {
        TagValue before = read.get();
        Plan plan = plan(target, () -> State.of(read.get()), State.of(before));
        Optional<TagValue> test = next(before, bits);
        if (test.isEmpty()) {
            plan.skip(name, "no test value differs from the value now");
        } else {
            plan.ways().add(way(name, plan, before, test.get(), write, write));
        }
        return plan;
    }

    // ---- attributes

    /** The one way of an attribute: the octets that it has. The command does not know what they mean. */
    static Plan attribute(EthipClient client, Device device, DataRef.Attribute a) {
        ClassId cls = new ClassId(a.classId());
        InstanceId instance = new InstanceId(a.instance());
        AttributeId attribute = new AttributeId(a.attribute().orElseThrow());
        CipData before = BaseCommand.await(client.getAttribute(device.target(), cls, instance, attribute));
        Plan plan = plan(a.toString(), () -> State.of(BaseCommand.await(
                client.getAttribute(device.target(), cls, instance, attribute))), State.of(before));
        Runnable write = () -> BaseCommand.await(client.setAttribute(device.target(), cls, instance, attribute,
                before));
        plan.ways().add(new Way("set-attribute", plan.target(), "set-attribute", State.of(before), State.of(before),
                before.hex(), false, plan.read(), write, write));
        return plan;
    }
}
