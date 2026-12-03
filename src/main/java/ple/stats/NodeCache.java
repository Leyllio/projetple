package ple.stats;

import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.fs.FSDataInputStream;
import org.apache.hadoop.fs.FSDataOutputStream;
import org.apache.hadoop.fs.FileStatus;
import org.apache.hadoop.fs.FileSystem;
import org.apache.hadoop.fs.Path;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Fusionne les compteurs de nœuds et charge le cache {@code nodes.tsv} dans les mappers.
 *
 * <p>Le cache est localisé par Hadoop ; {@link #load} essaie d'abord la copie locale
 * avant de retomber sur une lecture HDFS.</p>
 */
public final class NodeCache {
    private static final String FIELD_SEPARATOR = "\t";
    private static final String PART_PREFIX = "part-";
    private static final int MIN_NODE_COLUMNS = 2;

    private NodeCache() {
    }

    public static final class LoadResult {
        private final int files;
        private final long loaded;

        LoadResult(int files, long loaded) {
            this.files = files;
            this.loaded = loaded;
        }

        public int files() {
            return files;
        }

        public long loaded() {
            return loaded;
        }
    }

    public static long mergeNodes(Configuration conf, Path nodesDir, Path cacheFile) throws IOException {
        FileSystem fs = nodesDir.getFileSystem(conf);
        FileStatus[] statuses = fs.listStatus(nodesDir, path -> path.getName().startsWith(PART_PREFIX));
        long total = 0L;
        try (FSDataOutputStream outputStream = fs.create(cacheFile, true);
             BufferedWriter writer = new BufferedWriter(
                     new OutputStreamWriter(outputStream, StandardCharsets.UTF_8))) {
            for (FileStatus status : statuses) {
                total += copyNodeFile(fs, status.getPath(), writer);
            }
        }
        return total;
    }

    private static long copyNodeFile(FileSystem fs, Path path, BufferedWriter writer) throws IOException {
        long subtotal = 0L;
        try (FSDataInputStream stream = fs.open(path);
             BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] fields = line.split(FIELD_SEPARATOR, -1);
                if (fields.length < MIN_NODE_COLUMNS) {
                    continue;
                }
                long count = Long.parseLong(fields[1]);
                subtotal += count;
                writer.write(fields[0] + FIELD_SEPARATOR + count);
                writer.newLine();
            }
        }
        return subtotal;
    }

    public static LoadResult load(Configuration conf, URI[] cacheFiles, Map<String, Long> target)
            throws IOException {
        if (cacheFiles == null) {
            return new LoadResult(0, 0L);
        }
        int files = 0;
        long loaded = 0L;
        for (URI cached : cacheFiles) {
            files++;
            loaded += loadFile(conf, cached, target);
        }
        return new LoadResult(files, loaded);
    }

    private static long loadFile(Configuration conf, URI cached, Map<String, Long> target) throws IOException {
        File local = localCopy(cached);
        if (local != null) {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(new FileInputStream(local), StandardCharsets.UTF_8))) {
                return readNodes(reader, target);
            }
        }
        URI clean;
        try {
            clean = new URI(cached.getScheme(), cached.getAuthority(), cached.getPath(), null, null);
        } catch (Exception exception) {
            throw new IOException(exception);
        }
        FileSystem fs = FileSystem.get(clean, conf);
        try (FSDataInputStream stream = fs.open(new Path(clean));
             BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            return readNodes(reader, target);
        }
    }

    private static File localCopy(URI cached) {
        String fragment = cached.getFragment();
        if (fragment != null && !fragment.isEmpty()) {
            File file = new File(fragment);
            if (file.isFile()) {
                return file;
            }
        }
        File file = new File(new Path(cached.getPath()).getName());
        return file.isFile() ? file : null;
    }

    private static long readNodes(BufferedReader reader, Map<String, Long> target) throws IOException {
        long loaded = 0L;
        String line;
        while ((line = reader.readLine()) != null) {
            String[] fields = line.split(FIELD_SEPARATOR, -1);
            if (fields.length >= MIN_NODE_COLUMNS) {
                target.put(fields[0], Long.parseLong(fields[1]));
                loaded++;
            }
        }
        return loaded;
    }
}
