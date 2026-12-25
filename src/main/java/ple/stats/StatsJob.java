package ple.stats;

import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.conf.Configured;
import org.apache.hadoop.fs.FSDataInputStream;
import org.apache.hadoop.fs.FSDataOutputStream;
import org.apache.hadoop.fs.FileStatus;
import org.apache.hadoop.fs.FileSystem;
import org.apache.hadoop.fs.Path;
import org.apache.hadoop.io.LongWritable;
import org.apache.hadoop.io.NullWritable;
import org.apache.hadoop.io.Text;
import org.apache.hadoop.mapreduce.Job;
import org.apache.hadoop.mapreduce.Mapper;
import org.apache.hadoop.mapreduce.lib.input.FileInputFormat;
import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat;
import org.apache.hadoop.util.Tool;
import org.apache.hadoop.util.ToolRunner;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import ple.common.Archetypes;
import ple.common.Config;

public final class StatsJob extends Configured implements Tool {
    private static final String NALL_KEY = "ple.stats.nall";
    private static final String ARCHETYPES_PER_DECK_KEY = "ple.stats.archetypes.per.deck";
    private static final String FIELD_SEPARATOR = "\t";
    private static final String PAIR_SEPARATOR = ";";
    private static final String PREDICTION_FORMAT = "%.3f";
    private static final String CACHE_LINK = "#nodes.tsv";
    private static final String PART_PREFIX = "part-";
    private static final int MIN_EDGE_COLUMNS = 4;
    private static final int MIN_PAIR_COLUMNS = 2;
    private static final int MIN_NODE_COLUMNS = 2;
    private static final long MIN_TOTAL_OCCURRENCES = 1L;

    public StatsJob() {
    }

    public StatsJob(Configuration conf) {
        super(conf);
    }

    public enum Counters {
        EDGE_LINES,
        MISSING_NODE,
        STATS_ROWS,
        CACHE_FILES,
        LOADED_NODES
    }

    public static double expectedCount(long countU, long countV, long totalOccurrences,
                                       long archetypesPerDeck, boolean sameArchetype) {
        double decksPlayed = (double) totalOccurrences / (double) Math.max(1L, archetypesPerDeck);
        if (decksPlayed <= 0.0) {
            return 0.0;
        }
        double denominator = sameArchetype ? 2.0 * decksPlayed : decksPlayed;
        return ((double) countU * (double) countV) / denominator;
    }

    public static final class StatsMapper extends Mapper<LongWritable, Text, Text, NullWritable> {
        private final Map<String, Long> nodeCounts = new HashMap<>();
        private long totalOccurrences;
        private long archetypesPerDeck;

        @Override
        protected void setup(Context context) throws IOException {
            Configuration conf = context.getConfiguration();
            totalOccurrences = conf.getLong(NALL_KEY, MIN_TOTAL_OCCURRENCES);
            long defaultPerDeck = Archetypes.countPerDeck(Config.deckSize(conf), Config.archetypeSizes(conf));
            archetypesPerDeck = Math.max(1L, conf.getLong(ARCHETYPES_PER_DECK_KEY, defaultPerDeck));
            URI[] cacheFiles = context.getCacheFiles();
            if (cacheFiles == null) {
                return;
            }
            for (URI cached : cacheFiles) {
                context.getCounter(Counters.CACHE_FILES).increment(1L);
                loadCacheFile(conf, cached, context);
            }
        }

        private void loadCacheFile(Configuration conf, URI cached, Context context) throws IOException {
            URI clean;
            try {
                clean = new URI(cached.getScheme(), cached.getAuthority(), cached.getPath(), null, null);
            } catch (Exception exception) {
                throw new IOException(exception);
            }
            FileSystem fs = FileSystem.get(clean, conf);
            try (FSDataInputStream stream = fs.open(new Path(clean));
                 BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String[] fields = line.split(FIELD_SEPARATOR, -1);
                    if (fields.length >= MIN_NODE_COLUMNS) {
                        nodeCounts.put(fields[0], Long.parseLong(fields[1]));
                        context.getCounter(Counters.LOADED_NODES).increment(1L);
                    }
                }
            }
        }

        @Override
        protected void map(LongWritable key, Text value, Context context) throws IOException, InterruptedException {
            context.getCounter(Counters.EDGE_LINES).increment(1L);
            String[] columns = value.toString().split(FIELD_SEPARATOR, -1);
            if (columns.length < MIN_EDGE_COLUMNS) {
                return;
            }
            String[] pair = columns[0].split(PAIR_SEPARATOR, -1);
            if (pair.length < MIN_PAIR_COLUMNS) {
                return;
            }
            Long countU = nodeCounts.get(pair[0]);
            Long countV = nodeCounts.get(pair[1]);
            if (countU == null || countV == null) {
                context.getCounter(Counters.MISSING_NODE).increment(1L);
                return;
            }
            boolean sameArchetype = pair[0].equals(pair[1]);
            double prediction = expectedCount(countU, countV, totalOccurrences, archetypesPerDeck, sameArchetype);
            String output = String.join(PAIR_SEPARATOR, pair[0], pair[1], columns[1], columns[2], columns[3],
                    String.valueOf(countU), String.valueOf(countV),
                    String.format(Locale.ROOT, PREDICTION_FORMAT, prediction));
            context.write(new Text(output), NullWritable.get());
            context.getCounter(Counters.STATS_ROWS).increment(1L);
        }
    }

    private long mergeNodes(Path nodesDir, Path cacheFile) throws IOException {
        Configuration conf = getConf();
        FileSystem fs = nodesDir.getFileSystem(conf);
        long total = 0L;
        FileStatus[] statuses = fs.listStatus(nodesDir, path -> path.getName().startsWith(PART_PREFIX));
        try (FSDataOutputStream outputStream = fs.create(cacheFile, true);
             BufferedWriter writer = new BufferedWriter(
                     new OutputStreamWriter(outputStream, StandardCharsets.UTF_8))) {
            for (FileStatus status : statuses) {
                total += copyNodeFile(fs, status.getPath(), writer);
            }
        }
        return total;
    }

    private long copyNodeFile(FileSystem fs, Path path, BufferedWriter writer) throws IOException {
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

    @Override
    public int run(String[] args) throws Exception {
        if (args.length < 4) {
            System.err.println("Usage: stats <nodesDir> <edgesDir> <output> <cacheFile>");
            return 2;
        }
        Configuration conf = getConf();
        Path nodesDir = new Path(args[0]);
        Path edgesDir = new Path(args[1]);
        Path output = new Path(args[2]);
        Path cacheFile = new Path(args[3]);
        long total = mergeNodes(nodesDir, cacheFile);
        long archetypesPerDeck = Archetypes.countPerDeck(Config.deckSize(conf), Config.archetypeSizes(conf));
        conf.setLong(NALL_KEY, Math.max(total, MIN_TOTAL_OCCURRENCES));
        conf.setLong(ARCHETYPES_PER_DECK_KEY, archetypesPerDeck);
        Job job = Job.getInstance(conf, "ple-stats");
        job.setJarByClass(StatsJob.class);
        job.setMapperClass(StatsMapper.class);
        job.setNumReduceTasks(0);
        job.setOutputKeyClass(Text.class);
        job.setOutputValueClass(NullWritable.class);
        job.addCacheFile(new URI(cacheFile.toUri().toString() + CACHE_LINK));
        FileInputFormat.addInputPath(job, edgesDir);
        FileOutputFormat.setOutputPath(job, output);
        return job.waitForCompletion(true) ? 0 : 1;
    }

    public static void main(String[] args) throws Exception {
        System.exit(ToolRunner.run(new StatsJob(), args));
    }
}
