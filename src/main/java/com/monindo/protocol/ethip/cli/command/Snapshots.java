package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.CipValue;
import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.TagName;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.resolve.Structures;
import com.monindo.protocol.ethip.cli.resolve.TagList;
import com.monindo.protocol.ethip.cli.resolve.Values;
import com.monindo.protocol.ethip.cli.snapshot.Snapshot;
import com.monindo.protocol.ethip.client.logix.LogixClient;
import com.monindo.protocol.ethip.client.logix.TagResult;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Takes a snapshot of a device. It only reads. */
final class Snapshots {

    /** Tags of one read request. */
    private static final int BATCH = 40;

    private Snapshots() {
    }

    /**
     * Reads the identity and the tags. When the tags cannot be read, as on a device without
     * Logix tags, the snapshot holds the reason and no tag.
     *
     * @param context the run
     * @param device the device
     * @return the snapshot
     */
    static Snapshot take(Context context, Device device) {
        var client = context.session().client();
        Map<String, Object> identity = Identities.json(Identities.read(client, device));
        List<Snapshot.Tag> tags = new ArrayList<>();
        String tagError = null;
        try {
            LogixClient logix = client.logix(device.target());
            List<TagList.Entry> entries = TagsCommand.live(logix).tags();
            Map<String, Object> values = new LinkedHashMap<>();
            List<TagName> scalars = entries.stream().filter(e -> e.count() == 1)
                    .map(e -> new TagName(e.name())).toList();
            for (int i = 0; i < scalars.size(); i += BATCH) {
                for (TagResult r : BaseCommand.await(logix.readTags(scalars.subList(i,
                        Math.min(i + BATCH, scalars.size()))))) {
                    r.value().ifPresent(v -> {
                        if (v.elements().get(0) instanceof CipValue.Structure structure) {
                            Structures.decode(logix, r.name(), structure).ifPresent(
                                    s -> values.put(r.name().value(), Structures.content(s.get(0))));
                        } else {
                            values.put(r.name().value(), Values.json(v));
                        }
                    });
                }
            }
            for (TagList.Entry e : entries) {
                tags.add(new Snapshot.Tag(e.name(), e.type(), e.count(), values.get(e.name())));
            }
        } catch (EthipException e) {
            tagError = String.valueOf(e.getMessage());
            tags.clear();
            context.note("note: " + device + ": the tags cannot be read: " + tagError);
        }
        return new Snapshot(context.host().clock().instant().toString(), device.toString(), identity, tags, tagError);
    }
}
