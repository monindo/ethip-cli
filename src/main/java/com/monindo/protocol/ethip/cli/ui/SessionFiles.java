package com.monindo.protocol.ethip.cli.ui;

import com.monindo.protocol.ethip.cli.config.Limits;
import com.monindo.protocol.ethip.cli.config.SecureFiles;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * The files of one run of the page, in a private directory: what the browser sends, and what the commands write. The
 * browser names a file by its identifier, never by a path. Each job that uses files has its own directory. The files
 * go away with their job or with the run, except those that a person still needs ({@link #keep}). Thread-safe.
 */
final class SessionFiles implements AutoCloseable {

    /** The most octets of one file of the browser. */
    static final long MAX_UPLOAD = Limits.FILE_BYTES;
    /** The most files of the browser: the oldest one goes first. */
    static final int MAX_UPLOADS = 32;
    /** The most files of one job that the page lists. */
    static final int MAX_OUTPUTS = 512;
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._ -]{0,99}");

    /**
     * One file.
     *
     * @param id its identifier
     * @param name its name, without a directory
     * @param job the job that wrote it, or {@code null} for a file of the browser
     * @param path where it is
     * @param size its octets
     */
    record Entry(String id, String name, String job, Path path, long size) {

        Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("name", name);
            m.put("size", size);
            return m;
        }
    }

    private final Path parent;
    private final Map<String, Entry> files = new LinkedHashMap<>();
    private final Map<String, Path> jobs = new LinkedHashMap<>();
    private final Set<String> kept = new HashSet<>();
    private Path root;
    private long ids;

    /**
     * No file yet. The directory is made with the first one.
     *
     * @param parent the directory of the state of the CLI
     */
    SessionFiles(Path parent) {
        this.parent = parent;
    }

    private Path root() throws IOException {
        if (root == null) {
            SecureFiles.directories(parent);
            // Mode 0700.
            root = Files.createTempDirectory(parent, "ui-files-");
        }
        return root;
    }

    /**
     * Takes a file of the browser.
     *
     * @param name its name: letters, digits, spaces, dots, hyphens and underscores
     * @param content its content
     * @return the file, or empty when it is larger than {@link #MAX_UPLOAD}
     * @throws IllegalArgumentException if the name is not valid
     * @throws IOException if the file cannot be written
     */
    synchronized Optional<Entry> upload(String name, InputStream content) throws IOException {
        if (name == null || !NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("the name of the file has letters, digits, spaces and . _ - only");
        }
        byte[] octets = content.readNBytes((int) MAX_UPLOAD + 1);
        if (octets.length > MAX_UPLOAD) {
            return Optional.empty();
        }
        String id = "f" + ++ids;
        Path path = Files.createFile(root().resolve(id), SecureFiles.fileAttributes(root()));
        Files.write(path, octets);
        Entry e = new Entry(id, name, null, path, octets.length);
        files.put(id, e);
        List<Entry> uploads = files.values().stream().filter(f -> f.job() == null).toList();
        if (uploads.size() > MAX_UPLOADS) {
            Files.deleteIfExists(uploads.get(0).path());
            files.remove(uploads.get(0).id());
        }
        return Optional.of(e);
    }

    /** A file of the session. */
    synchronized Optional<Entry> find(String id) {
        return Optional.ofNullable(files.get(id));
    }

    /**
     * Makes the directory of one job, with a copy of the files that the command reads in {@code in1}, {@code in2} and
     * so on.
     *
     * @throws IOException if a file is gone or cannot be copied
     */
    synchronized Path open(String job, List<String> inputs) throws IOException {
        Path dir = root().resolve(job);
        SecureFiles.directories(dir);
        jobs.put(job, dir);
        for (int i = 0; i < inputs.size(); i++) {
            Entry e = files.get(inputs.get(i));
            if (e == null) {
                throw new IOException("a file of the session is gone: choose it again");
            }
            Path in = dir.resolve("in" + (i + 1));
            SecureFiles.directories(in);
            Files.copy(e.path(), in.resolve(e.name()));
        }
        return dir;
    }

    /** The files that a job wrote. */
    synchronized List<Entry> written(String job) throws IOException {
        Path dir = jobs.get(job);
        if (dir == null) {
            return List.of();
        }
        List<Entry> known = files.values().stream().filter(e -> job.equals(e.job())).toList();
        if (!known.isEmpty()) {
            return known;
        }
        List<Path> found;
        try (Stream<Path> s = Files.walk(dir, 2)) {
            found = s.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                    .filter(p -> !dir.relativize(p).getName(0).toString().matches("in[0-9]+"))
                    .sorted().limit(MAX_OUTPUTS).toList();
        }
        List<Entry> out = new ArrayList<>();
        for (Path p : found) {
            Entry e = new Entry("f" + ++ids, String.valueOf(p.getFileName()), job, p, Files.size(p));
            files.put(e.id(), e);
            out.add(e);
        }
        return out;
    }

    /** Writes the files of a job as one ZIP archive. */
    void archive(String job, OutputStream out) throws IOException {
        List<Entry> all;
        synchronized (this) {
            all = files.values().stream().filter(e -> job.equals(e.job())).toList();
        }
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (Entry e : all) {
                zip.putNextEntry(new ZipEntry(e.name()));
                Files.copy(e.path(), zip);
                zip.closeEntry();
            }
        }
    }

    /** Keeps the files of a job after the end of the run: a person needs them to repair a device. */
    synchronized void keep(String job) {
        kept.add(job);
    }

    /** Deletes the files of a job. Those that a person still needs stay. */
    synchronized void drop(String job) {
        Path dir = jobs.get(job);
        if (dir == null || kept.contains(job)) {
            return;
        }
        jobs.remove(job);
        files.values().removeIf(e -> job.equals(e.job()));
        delete(dir);
    }

    /** The directories that stay after {@link #close()}. */
    synchronized List<Path> kept() {
        return kept.stream().filter(jobs::containsKey).map(jobs::get).sorted().toList();
    }

    /** Deletes every file, except those of a job that must stay. */
    @Override
    public synchronized void close() {
        if (root == null) {
            return;
        }
        for (String job : List.copyOf(jobs.keySet())) {
            drop(job);
        }
        files.values().stream().filter(e -> e.job() == null).forEach(e -> delete(e.path()));
        files.clear();
        if (kept().isEmpty()) {
            delete(root);
        }
    }

    private static void delete(Path path) {
        try {
            Files.walkFileTree(path, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                    Files.delete(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException e) throws IOException {
                    Files.delete(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            // The directory is private: what stays there can be read by its owner only.
        }
    }
}
