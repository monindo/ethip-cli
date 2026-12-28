package com.monindo.protocol.ethip.cli.command;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.client.CipConnection;
import com.monindo.protocol.ethip.client.ConnectionOptions;
import com.monindo.protocol.ethip.client.EthipClient;
import com.monindo.protocol.ethip.client.IoConnection;
import com.monindo.protocol.ethip.client.IoOptions;
import com.monindo.protocol.ethip.client.logix.LogixClient;
import com.monindo.protocol.ethip.client.pccc.PcccClient;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Each function of the client is in {@code probe}, in {@code probe-write}, or left out for a reason. */
class ProbeCoverageTest {

    /** Checked by {@code probe}. */
    private static final List<String> PROBE = List.of(
            "EthipClient.identify(EthipTarget)", "EthipClient.discover(InetSocketAddress,Duration)",
            "EthipClient.getAttribute(EthipTarget,ClassId,InstanceId,AttributeId)",
            "EthipClient.getAllAttributes(EthipTarget,ClassId,InstanceId)",
            "EthipClient.getAttributeList(EthipTarget,ClassId,InstanceId,List)",
            "EthipClient.send(EthipTarget,ServiceRequest)", "EthipClient.channel(EthipTarget)",
            "EthipClient.openConnection(EthipTarget,ConnectionOptions)",
            "EthipClient.openIo(EthipTarget,IoOptions,IoListener)", "EthipClient.logix(EthipTarget)",
            "EthipClient.logix(MessageChannel)", "EthipClient.pccc(EthipTarget)", "EthipClient.statistics()",
            "Builder.originator(int,long)", "Builder.limits(ClientLimits)", "Builder.diagnostics(DiagnosticListener)",
            "Builder.anomalyReports(boolean)",
            "CipConnection.send(ServiceRequest)", "CipConnection.sendAll(List)", "CipConnection.size()",
            "CipConnection.maxRequestOctets()", "CipConnection.closeAsync()",
            "ConnectionOptions.defaults()", "ConnectionOptions.withSize(int)",
            "ConnectionOptions.withKey(ElectronicKey)",
            "IoConnection.input()", "IoConnection.inputInterval()", "IoConnection.outputInterval()",
            "IoConnection.multicast()", "IoConnection.closeAsync()",
            "IoOptions.inputOnly(int,int,int)", "IoOptions.listenOnly(int,int,int)", "Builder.multicast(boolean)",
            "Builder.intervals(Duration,Duration)",
            "LogixClient.listTags()", "LogixClient.listTags(StructureTags)", "LogixClient.listPrograms()",
            "LogixClient.listProgramTags(String)", "LogixClient.listProgramTags(String,StructureTags)",
            "LogixClient.readTemplate(int)", "LogixClient.changeToken()", "LogixClient.readTag(TagName,int)",
            "LogixClient.readTag(SymbolInstance,int)", "LogixClient.readTags(List)",
            "LogixClient.readStructure(TagName)", "LogixClient.readStructures(TagName,int)",
            "LogixClient.decodeStructures(TagName,Structure)",
            "LogixClient.subscribe(List,Duration,TagListener)",
            "PcccClient.read(String)", "PcccClient.read(DataAddress,int)", "PcccClient.readStrings(DataAddress,int)",
            "PcccClient.readPlc5Words(DataAddress,int)", "PcccClient.readPlc5Typed(DataAddress)",
            "PcccClient.readPlc5Typed(DataAddress,int)", "PcccClient.readPlc5TypedStrings(DataAddress,int)");

    /** Checked by {@code probe-write}: the earlier value goes back. */
    private static final List<String> WRITE = List.of(
            "EthipClient.setAttribute(EthipTarget,ClassId,InstanceId,AttributeId,CipData)",
            "LogixClient.writeTag(TagName,TagValue)", "LogixClient.writeTag(SymbolInstance,TagValue)",
            "LogixClient.writeStructure(TagName,LogixStructure)",
            "LogixClient.writeStructures(TagName,Structure,int)",
            "LogixClient.writeStructures(SymbolInstance,Structure,int)",
            "LogixClient.readModifyWrite(TagName,CipType,long,long)",
            "PcccClient.write(DataAddress,TagValue)", "PcccClient.writeStrings(DataAddress,List)",
            "PcccClient.writePlc5Words(DataAddress,TagValue)", "PcccClient.writePlc5Typed(DataAddress,CipValue)",
            "PcccClient.writePlc5TypedStrings(DataAddress,List)");

    /** Checked by {@code probe-write}, each with an option of its own: nothing puts them back. */
    private static final List<String> ACTIONS = List.of("IoOptions.exclusiveOwner(int,int,int,int)",
            "IoConnection.output(CipData)", "IoConnection.run(boolean)",
            // The path of the connection only: the command sends no configuration data.
            "Builder.configuration(int,CipData)");

    /** Left out, each group for one reason. */
    private static final List<List<String>> EXCLUDED = List.of(
            // The same request as another function that is checked.
            List.of("LogixClient.readTag(String)", "PcccClient.writePlc5Typed(DataAddress,TagValue)",
                    "LogixClient.subscribe(List,Duration,double,TagListener)", "EthipClient.pccc(MessageChannel)",
                    "CipConnection.close()", "IoConnection.close()"),
            // They send no request of their own, or concern this computer only.
            List.of("EthipClient.builder()", "EthipClient.connect()", "EthipClient.close()", "Builder.build()",
                    "Builder.callbackExecutor(Executor)"),
            // The command keeps the default of the library.
            List.of("Builder.retries(int)", "Builder.acceptRepliesWithoutReplyBit(boolean)"),
            // No known device needs another value.
            List.of("Builder.timeoutMultiplier(int)", "Builder.priority(Priority)",
                    "Builder.runIdleHeader(boolean,boolean)", "Builder.electronicKey(ElectronicKey)"));

    @Test
    void everyFunctionOfTheClientHasALevelOrAReason() {
        TreeSet<String> known = new TreeSet<>(PROBE);
        known.addAll(WRITE);
        known.addAll(ACTIONS);
        EXCLUDED.forEach(known::addAll);
        assertThat(known).hasSize(PROBE.size() + WRITE.size() + ACTIONS.size()
                + EXCLUDED.stream().mapToInt(List::size).sum());
        TreeSet<String> real = Stream.of(EthipClient.class, EthipClient.Builder.class, CipConnection.class,
                IoConnection.class, IoOptions.class, IoOptions.Builder.class, ConnectionOptions.class,
                LogixClient.class, PcccClient.class).flatMap(c -> Arrays.stream(c.getDeclaredMethods()))
                .filter(m -> Modifier.isPublic(m.getModifiers()) && !m.isSynthetic() && !accessor(m))
                .map(ProbeCoverageTest::name).collect(Collectors.toCollection(TreeSet::new));
        assertThat(known).isEqualTo(real);
    }

    /** The options are values: only their factories choose a request. */
    private static boolean accessor(Method m) {
        return (m.getDeclaringClass() == IoOptions.class || m.getDeclaringClass() == ConnectionOptions.class)
                && !Modifier.isStatic(m.getModifiers()) && !m.getName().startsWith("with");
    }

    private static String name(Method m) {
        return m.getDeclaringClass().getSimpleName() + "." + m.getName() + Arrays.stream(m.getParameterTypes())
                .map(Class::getSimpleName).collect(Collectors.joining(",", "(", ")"));
    }
}
