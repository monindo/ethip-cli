package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.client.logix.StructureTags;
import com.monindo.protocol.ethip.client.logix.Template;
import java.util.ArrayList;
import java.util.List;
import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;

/** {@code ethip template}: the members of a structure type. */
@Command(name = "template", description = "Show the members of a structure template of a Logix controller.")
public final class TemplateCommand extends DeviceCommand {

    @Parameters(index = "1", paramLabel = "ID", description = "The template id, or the name of a structure tag of the "
            + "controller.")
    private String id;

    /** Makes the command. */
    public TemplateCommand(Context context) {
        super(context, "template");
    }

    @Override
    public Integer call() {
        format();
        Device device = device();
        var logix = logix(device);
        int template = com.monindo.protocol.ethip.cli.resolve.ClassNames.number(id, 0xFFF).orElse(-1);
        if (template < 0) {
            template = await(logix.listTags(StructureTags.ALL)).stream().filter(t -> t.name().equals(id))
                    .findFirst().flatMap(t -> t.templateId())
                    .orElseThrow(() -> new CliException(ExitCode.USAGE, "no structure tag of the controller is '"
                            + com.monindo.protocol.ethip.cli.output.Text.oneLine(id) + "'"));
        }
        Template t = await(logix.readTemplate(template));
        Table table = new Table("MEMBER", "TYPE", "INFO", "OFFSET");
        List<Object> members = new ArrayList<>();
        for (var m : t.members()) {
            table.row(m.name(), String.format("0x%04X", m.type()), m.info(), m.offset());
            members.add(map("name", m.name(), "type", m.type(), "info", m.info(), "offset", m.offset()));
        }
        emit(map("device", device.toString(), "id", t.id(), "name", t.name(), "handle", t.handle(), "size",
                t.structureSize(), "members", members), () -> t.name() + " (" + t.structureSize() + " octets)"
                        + System.lineSeparator() + table.render());
        return ExitCode.SUCCESS.code();
    }
}
