package ple.stats;

import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.conf.Configured;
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

import java.io.IOException;
import java.net.URI;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Partie III : calcul observé/prévu pour chaque arête.
 *
 * <p>Le cache des nœuds est chargé dans chaque mapper via le DistributedCache. Pour une
 * arête (u,v), le job écrit le nombre observé, les victoires et l'espérance
 * {@code N(u) * N(v) / N_all}. Le résultat est un CSV par arête, utilisé pour les
 * nuages de points et la régression.</p>
 */
public final class StatsJob extends Configured implements Tool {
    private static final String NALL_KEY = "ple.stats.nall";
    private static final String FIELD_SEPARATOR = "\t";
    private static final String PAIR_SEPARATOR = ";";
    private static final String PREDICTION_FORMAT = "%.3f";
    private static final String CACHE_LINK = "#nodes.tsv";
    private static final int MIN_EDGE_COLUMNS = 4;
    private static final int MIN_PAIR_COLUMNS = 2;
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

    public static final class StatsMapper extends Mapper<LongWritable, Text, Text, NullWritable> {
        private final Map<String, Long> nodeCounts = new HashMap<>();
        private long totalOccurrences;

        @Override
        protected void setup(Context context) throws IOException {
            Configuration conf = context.getConfiguration();
            totalOccurrences = conf.getLong(NALL_KEY, MIN_TOTAL_OCCURRENCES);
            NodeCache.LoadResult result = NodeCache.load(conf, context.getCacheFiles(), nodeCounts);
            context.getCounter(Counters.CACHE_FILES).increment(result.files());
            context.getCounter(Counters.LOADED_NODES).increment(result.loaded());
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
            double prediction = (double) countU * (double) countV / (double) totalOccurrences;
            String output = String.join(PAIR_SEPARATOR, pair[0], pair[1], columns[1], columns[2], columns[3],
                    String.valueOf(countU), String.valueOf(countV),
                    String.format(Locale.ROOT, PREDICTION_FORMAT, prediction));
            context.write(new Text(output), NullWritable.get());
            context.getCounter(Counters.STATS_ROWS).increment(1L);
        }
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
        long total = NodeCache.mergeNodes(conf, nodesDir, cacheFile);
        conf.setLong(NALL_KEY, Math.max(total, MIN_TOTAL_OCCURRENCES));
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
