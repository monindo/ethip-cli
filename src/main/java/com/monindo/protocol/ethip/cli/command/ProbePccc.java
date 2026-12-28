package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.CipType;
import com.monindo.protocol.ethip.TagValue;
import com.monindo.protocol.ethip.cli.resolve.Values;
import com.monindo.protocol.ethip.client.pccc.DataAddress;
import com.monindo.protocol.ethip.client.pccc.FileType;
import com.monindo.protocol.ethip.client.pccc.PcccClient;
import java.util.ArrayList;
import java.util.List;

/** The PCCC reads of {@code ethip probe}, for one address that the user names. */
final class ProbePccc {

    private static final String REFUSED = "the value, or a refusal: a controller has the commands of its family only";

    private ProbePccc() {
    }

    /** The checks of one address: the SLC 500 and MicroLogix commands, then the PLC-5 commands. */
    static List<Runnable> steps(ProbeRun run, PcccClient pccc, DataAddress address) {
        List<Runnable> steps = new ArrayList<>();
        String name = "pccc " + address;
        if (address.type() == FileType.STRING) {
            steps.add(() -> run.check(name + " slc", REFUSED,
                    facts -> strings(BaseCommand.await(pccc.readStrings(address, 1)), facts)));
            steps.add(() -> run.check(name + " plc5-typed", REFUSED,
                    facts -> strings(BaseCommand.await(pccc.readPlc5TypedStrings(address, 1)), facts)));
            return steps;
        }
        steps.add(() -> run.check(name + " slc", REFUSED, facts -> value(
                BaseCommand.await(pccc.read(address.toString())), facts)));
        if (address.bit().isPresent()) {
            return steps;
        }
        steps.add(() -> run.check(name + " slc, two elements", REFUSED,
                facts -> value(BaseCommand.await(pccc.read(address, 2)), facts)));
        if (address.type() == FileType.INTEGER || address.type() == FileType.BINARY) {
            steps.add(() -> run.check(name + " slc, bit 0", REFUSED,
                    facts -> value(BaseCommand.await(pccc.read(address + "/0")), facts)));
        }
        steps.add(() -> run.check(name + " plc5-words", REFUSED,
                facts -> value(BaseCommand.await(pccc.readPlc5Words(address, words(address))), facts)));
        steps.add(() -> run.check(name + " plc5-typed", REFUSED,
                facts -> value(BaseCommand.await(pccc.readPlc5Typed(address)), facts)));
        steps.add(() -> run.check(name + " plc5-typed, two elements", REFUSED,
                facts -> value(BaseCommand.await(pccc.readPlc5Typed(address, 2)), facts)));
        return steps;
    }

    /** The 16-bit words of one element. */
    private static int words(DataAddress address) {
        return address.type().dataType().map(CipType::size).orElse(2) / 2;
    }

    private static ProbeRun.Result value(TagValue value, java.util.Map<String, Object> facts) {
        facts.put("value", ProbeRun.text(Values.plain(value)));
        facts.put("type", Values.typeOf(value).map(Enum::name).orElse(null));
        return ProbeRun.pass(Values.plain(value));
    }

    private static ProbeRun.Result strings(List<String> values, java.util.Map<String, Object> facts) {
        facts.put("value", ProbeRun.text(values.get(0)));
        return ProbeRun.pass("'" + values.get(0) + "': write in the e-mail if this text is correct");
    }
}
