package com.monindo.protocol.ethip.cli.config;

import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.ExitCode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** The site profiles of the configuration directory. */
public final class Profiles {

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,63}");
    private static final String SUFFIX = ".yaml";

    private final Dirs dirs;

    /** The profiles of these directories. */
    public Profiles(Dirs dirs) {
        this.dirs = dirs;
    }

    /** The file of a profile; a name that is not safe is a usage error. */
    public Path file(String name) {
        if (!NAME.matcher(name).matches()) {
            throw new CliException(ExitCode.USAGE, "a site name has 1 to 64 letters, digits, '.', '_' or '-'");
        }
        return dirs.sites().resolve(name + SUFFIX);
    }

    /** Reads a profile. */
    public SiteProfile load(String name) {
        Path file = file(name);
        try {
            return SiteProfile.read(name, SecureFiles.read(file, Limits.FILE_BYTES), file.toString());
        } catch (IOException e) {
            throw new CliException(ExitCode.USAGE, "site profile '" + name + "': " + SecureFiles.reason(e));
        }
    }

    /** Writes a profile. */
    public void save(SiteProfile profile) {
        locked(() -> {
            SecureFiles.write(file(profile.name()), profile.write());
            return true;
        });
    }

    /**
     * Changes a profile and keeps the rest of its file, comments included. Two programs that change one profile at the
     * same time do it one after the other: each one reads the file that the other wrote.
     *
     * @param name the name of the profile
     * @param change gives the new values from the values of the file
     * @return whether the comments and the order of the file stayed; {@code false} when the file had a form that only a
     *         new file could replace
     */
    public boolean change(String name, UnaryOperator<SiteProfile> change) {
        Path file = file(name);
        load(name);
        return locked(() -> {
            String text = SecureFiles.read(file, Limits.FILE_BYTES);
            SiteProfile now = SiteProfile.read(name, text, file.toString());
            SiteProfile next = change.apply(now);
            Optional<String> edited = ProfileEdit.apply(text, now, next);
            SecureFiles.write(file, edited.orElseGet(next::write));
            return edited.isPresent();
        });
    }

    private interface Work {
        boolean run() throws IOException;
    }

    private boolean locked(Work work) {
        try {
            return SecureFiles.exclusive(dirs.sites().resolve(".lock"), work::run);
        } catch (IOException e) {
            throw new CliException(ExitCode.INTERNAL, "cannot write the profile: " + SecureFiles.reason(e));
        }
    }

    /** The names of the profiles, sorted. */
    public List<String> names() {
        List<String> out = new ArrayList<>();
        if (Files.isDirectory(dirs.sites())) {
            try (Stream<Path> files = Files.list(dirs.sites())) {
                files.map(f -> String.valueOf(f.getFileName())).filter(f -> f.endsWith(SUFFIX))
                        .map(f -> f.substring(0, f.length() - SUFFIX.length()))
                        .filter(f -> NAME.matcher(f).matches()).sorted().forEach(out::add);
            } catch (IOException e) {
                throw new CliException(ExitCode.INTERNAL, "cannot list the profiles: " + SecureFiles.reason(e));
            }
        }
        return out;
    }

    /** Deletes a profile; {@code false} when there is none. */
    public boolean delete(String name) {
        try {
            boolean done = Files.deleteIfExists(file(name));
            if (done && defaultName().filter(name::equals).isPresent()) {
                Files.deleteIfExists(defaultFile());
            }
            return done;
        } catch (IOException e) {
            throw new CliException(ExitCode.INTERNAL, "cannot delete the profile: " + SecureFiles.reason(e));
        }
    }

    /** The default site, set by {@code site use}. */
    public Optional<String> defaultName() {
        if (!Files.isRegularFile(defaultFile())) {
            return Optional.empty();
        }
        try {
            String name = SecureFiles.read(defaultFile(), 100).strip();
            file(name);
            return Optional.of(name);
        } catch (IOException e) {
            throw new CliException(ExitCode.USAGE, "the default site cannot be read: " + SecureFiles.reason(e));
        }
    }

    /** Makes a profile the default. */
    public void use(String name) {
        load(name);
        try {
            SecureFiles.write(defaultFile(), name + "\n");
        } catch (IOException e) {
            throw new CliException(ExitCode.INTERNAL, "cannot set the default site: " + SecureFiles.reason(e));
        }
    }

    /** Has no default site any more. */
    public void useNone() {
        try {
            Files.deleteIfExists(defaultFile());
        } catch (IOException e) {
            throw new CliException(ExitCode.INTERNAL, "cannot remove the default site: " + SecureFiles.reason(e));
        }
    }

    private Path defaultFile() {
        return dirs.config().resolve("default-site");
    }
}
