package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.AttributeId;
import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.ClassId;
import com.monindo.protocol.ethip.InstanceId;
import com.monindo.protocol.ethip.MalformedMessageException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.resolve.ClassNames;
import com.monindo.protocol.ethip.cli.resolve.Device;
import java.util.ArrayList;
import java.util.List;
import picocli.CommandLine.Command;

/** {@code ethip objects}: the object classes that the Message Router lists. */
@Command(name = "objects", description = "List the object classes of a device, from its Message Router. Many devices "
        + "do not give this list.")
public final class ObjectsCommand extends DeviceCommand {

    /** Makes the command. */
    public ObjectsCommand(Context context) {
        super(context, "objects");
    }

    @Override
    public Integer call() {
        format();
        Device device = device();
        CipData d = await(client().getAttribute(device.target(), new ClassId(2), new InstanceId(1),
                new AttributeId(1)));
        if (d.length() < 2 || d.length() < 2 + 2 * d.unsigned(0, 2)) {
            throw new MalformedMessageException("the object list is shorter than its count");
        }
        Table table = new Table("CLASS", "NAME");
        List<Object> classes = new ArrayList<>();
        for (int i = 0; i < d.unsigned(0, 2); i++) {
            long id = d.unsigned(2 + 2 * i, 2);
            table.row(id, ClassNames.name(id));
            classes.add(map("class", id, "name", ClassNames.name(id)));
        }
        emitTable(map("device", device.toString(), "classes", classes), table);
        return ExitCode.SUCCESS.code();
    }
}
