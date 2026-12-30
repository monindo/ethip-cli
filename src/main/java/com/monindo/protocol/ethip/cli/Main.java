package com.monindo.protocol.ethip.cli;

import com.monindo.protocol.ethip.cli.command.UiCommand;
import com.monindo.protocol.ethip.cli.command.McpCommand;
import com.monindo.protocol.ethip.cli.command.CheckoutCommand;
import com.monindo.protocol.ethip.cli.command.IoCommand;
import com.monindo.protocol.ethip.cli.command.ProbeCommand;
import com.monindo.protocol.ethip.cli.command.ProbeWriteCommand;
import com.monindo.protocol.ethip.cli.command.AuditCommand;
import com.monindo.protocol.ethip.cli.command.DiffCommand;
import com.monindo.protocol.ethip.cli.command.SnapshotCommand;
import com.monindo.protocol.ethip.cli.command.SurveyCommand;
import com.monindo.protocol.ethip.cli.command.UndoCommand;
import com.monindo.protocol.ethip.cli.command.AssemblyCommand;
import com.monindo.protocol.ethip.cli.command.AttrCommand;
import com.monindo.protocol.ethip.cli.command.ChassisCommand;
import com.monindo.protocol.ethip.cli.command.CompleteCommand;
import com.monindo.protocol.ethip.cli.command.CompletionCommand;
import com.monindo.protocol.ethip.cli.command.DescribeCommand;
import com.monindo.protocol.ethip.cli.command.DiscoverCommand;
import com.monindo.protocol.ethip.cli.command.DoctorCommand;
import com.monindo.protocol.ethip.cli.command.IdentifyCommand;
import com.monindo.protocol.ethip.cli.command.NetworkCommand;
import com.monindo.protocol.ethip.cli.command.ObjectsCommand;
import com.monindo.protocol.ethip.cli.command.PcccCommand;
import com.monindo.protocol.ethip.cli.command.PingCommand;
import com.monindo.protocol.ethip.cli.command.ProgramsCommand;
import com.monindo.protocol.ethip.cli.command.ReadCommand;
import com.monindo.protocol.ethip.cli.command.ResetCommand;
import com.monindo.protocol.ethip.cli.command.RestoreCommand;
import com.monindo.protocol.ethip.cli.command.ServeCommand;
import com.monindo.protocol.ethip.cli.command.ServiceCommand;
import com.monindo.protocol.ethip.cli.command.SimCommand;
import com.monindo.protocol.ethip.cli.command.SiteCommand;
import com.monindo.protocol.ethip.cli.command.SkillsCommand;
import com.monindo.protocol.ethip.cli.command.TagsCommand;
import com.monindo.protocol.ethip.cli.command.TemplateCommand;
import com.monindo.protocol.ethip.cli.command.VersionCommand;
import com.monindo.protocol.ethip.cli.command.WatchCommand;
import com.monindo.protocol.ethip.cli.command.WriteCommand;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.PrintWriter;
import picocli.CommandLine;

/** The entry point of the {@code ethip} command. */
public final class Main {

    private Main() {
    }

    /**
     * Runs one command and exits with its exit code. This is the only call of {@code System.exit} in the CLI (D-34):
     * the exit code is the result of a command line.
     *
     * @param args the arguments of the command line
     */
    public static void main(String[] args) {
        PrintWriter out = writer(System.out);
        PrintWriter err = writer(System.err);
        int code = run(args, out, err, System.console() != null);
        out.flush();
        err.flush();
        System.exit(code);
    }

    /**
     * Runs one command.
     *
     * @param args the arguments of the command line
     * @param out where the data goes
     * @param err where the diagnostics go
     * @param terminal whether a person reads the output: the default output format follows it
     * @return the exit code, one of {@link ExitCode}
     */
    public static int run(String[] args, PrintWriter out, PrintWriter err, boolean terminal) {
        return run(args, out, err, terminal, Host.system());
    }

    /**
     * Runs one command on a host.
     *
     * @return the exit code, one of {@link ExitCode}
     */
    public static int run(String[] args, PrintWriter out, PrintWriter err, boolean terminal, Host host) {
        RootCommand root = new RootCommand();
        try (Context context = new Context(out, err, terminal, root, host)) {
            return commandLine(context, root).execute(args);
        }
    }

    /** The command tree of a context, with its output streams and failure handlers. */
    static CommandLine commandLine(Context context, RootCommand root) {
        CommandLine cl = new CommandLine(root);
        cl.addSubcommand(new DescribeCommand(context));
        cl.addSubcommand(new DoctorCommand(context));
        cl.addSubcommand(new DiscoverCommand(context));
        cl.addSubcommand(new IdentifyCommand(context));
        cl.addSubcommand(new PingCommand(context));
        cl.addSubcommand(new ChassisCommand(context));
        cl.addSubcommand(new ObjectsCommand(context));
        cl.addSubcommand(new NetworkCommand(context));
        cl.addSubcommand(new ReadCommand(context));
        cl.addSubcommand(new WriteCommand(context));
        cl.addSubcommand(new WatchCommand(context));
        cl.addSubcommand(new ProgramsCommand(context));
        cl.addSubcommand(new TemplateCommand(context));
        cl.addSubcommand(new ServiceCommand(context));
        cl.addSubcommand(new ResetCommand(context));
        cl.addSubcommand(new SimCommand(context));
        cl.addSubcommand(new ServeCommand(context));
        cl.addSubcommand(new SurveyCommand(context));
        cl.addSubcommand(new SnapshotCommand(context));
        cl.addSubcommand(new DiffCommand(context));
        cl.addSubcommand(new RestoreCommand(context));
        cl.addSubcommand(new UndoCommand(context));
        cl.addSubcommand(new CheckoutCommand(context));
        cl.addSubcommand(new ProbeCommand(context));
        cl.addSubcommand(new ProbeWriteCommand(context));
        cl.addSubcommand(new McpCommand(context));
        cl.addSubcommand(new UiCommand(context));
        group(cl, new IoCommand(), new IoCommand.Listen(context), new IoCommand.Run(context));
        group(cl, new AuditCommand(), new AuditCommand.Log(context), new AuditCommand.Health(context));
        group(cl, new SkillsCommand(context), new SkillsCommand.ListSkills(context), new SkillsCommand.Show(context),
                new SkillsCommand.Install(context), new SkillsCommand.Update(context),
                new SkillsCommand.Remove(context));
        cl.addSubcommand(new CompletionCommand(context));
        cl.addSubcommand(new CompleteCommand(context));
        cl.addSubcommand(new VersionCommand(context));
        group(cl, new PcccCommand(), ReadCommand.pccc(context), WriteCommand.pccc(context));
        group(cl, new AttrCommand(), new AttrCommand.Get(context), new AttrCommand.ListAttributes(context),
                new AttrCommand.Set(context));
        group(cl, new AssemblyCommand(), new AssemblyCommand.Get(context), new AssemblyCommand.Set(context));
        group(cl, new TagsCommand(), new TagsCommand.ListTags(context), new TagsCommand.Export(context),
                new TagsCommand.Check(context), new TagsCommand.Diff(context));
        group(cl, new SiteCommand(), new SiteCommand.Add(context), new SiteCommand.ListSites(context),
                new SiteCommand.Show(context), new SiteCommand.SetSite(context),
                new SiteCommand.Use(context), new SiteCommand.Remove(context));
        // An argument never names a file of arguments. Set after the subcommands, for all of them.
        cl.setExpandAtFiles(false);
        cl.setOut(context.outWriter());
        cl.setErr(context.errWriter());
        cl.setParameterExceptionHandler(Failures::usage);
        cl.setExecutionExceptionHandler(Failures::execution);
        return cl;
    }

    private static void group(CommandLine parent, Object group, Object... commands) {
        CommandLine g = new CommandLine(group);
        for (Object command : commands) {
            g.addSubcommand(command);
        }
        parent.addSubcommand(g);
    }

    private static PrintWriter writer(PrintStream stream) {
        return new PrintWriter(new OutputStreamWriter(stream, stream.charset()), true);
    }
}
