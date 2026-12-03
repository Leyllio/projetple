package ple.stats;

import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.conf.Configured;
import org.apache.hadoop.fs.Path;
import org.apache.hadoop.io.LongWritable;
import org.apache.hadoop.io.Text;
import org.apache.hadoop.mapreduce.Job;
import org.apache.hadoop.mapreduce.Mapper;
import org.apache.hadoop.mapreduce.Reducer;
import org.apache.hadoop.mapreduce.lib.input.FileInputFormat;
import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat;
import org.apache.hadoop.util.Tool;
import org.apache.hadoop.util.ToolRunner;

import java.io.IOException;
import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;

import ple.common.Config;
import ple.common.JobUtil;

/**
 * Variante agrégée de {@link StatsJob} pour les très gros graphes.
 *
 * <p>Le job calcule les mêmes métriques en double précision mais n'écrit qu'une ligne
 * {@code SUMMARY} et un top-K d'outliers, au lieu d'une ligne par arête. Il est utilisé
 * pour l'étude 1–8 du 100K et pour les decks complets du master.</p>
 */
public final class AggregateStatsJob extends Configured implements Tool {
    private static final String NALL_KEY = "ple.stats.nall";
    private static final String FIELD_SEPARATOR = "\t";
    private static final String PAIR_SEPARATOR = ";";
    private static final String VALUE_SEPARATOR = ";";
    private static final String CACHE_LINK = "#nodes.tsv";
    private static final String SUMMARY_KEY = "__SUMMARY__";
    private static final String OUTLIER_KEY = "__OUTLIER__";
    private static final String SUMMARY_LABEL = "SUMMARY";
    private static final String OUTLIER_LABEL = "OUTLIER";
    private static final int MIN_EDGE_COLUMNS = 4;
    private static final int MIN_PAIR_COLUMNS = 2;
    private static final long MIN_TOTAL_OCCURRENCES = 1L;

    public AggregateStatsJob() {
    }

    public AggregateStatsJob(Configuration conf) {
        super(conf);
    }

    public enum Counters {
        EDGE_LINES,
        MISSING_NODE,
        CACHE_FILES,
        LOADED_NODES,
        ZERO_EXPECTED,
        SUMMARY_ROWS,
        OUTLIER_ROWS
    }

    private static final class Accumulator {
        private long points;
        private long zeroExpected;
        private double sumX;
        private double sumY;
        private double sumX2;
        private double sumY2;
        private double sumXY;
        private double sumChi2;

        void add(double expected, double observed) {
            points++;
            sumX += expected;
            sumY += observed;
            sumX2 += expected * expected;
            sumY2 += observed * observed;
            sumXY += expected * observed;
            if (expected > 0.0) {
                double diff = observed - expected;
                sumChi2 += diff * diff / expected;
            } else {
                zeroExpected++;
            }
        }

        void merge(Accumulator other) {
            points += other.points;
            zeroExpected += other.zeroExpected;
            sumX += other.sumX;
            sumY += other.sumY;
            sumX2 += other.sumX2;
            sumY2 += other.sumY2;
            sumXY += other.sumXY;
            sumChi2 += other.sumChi2;
        }

        String toFields() {
            return String.join(VALUE_SEPARATOR,
                    Long.toString(points),
                    Double.toString(sumX),
                    Double.toString(sumY),
                    Double.toString(sumX2),
                    Double.toString(sumY2),
                    Double.toString(sumXY),
                    Double.toString(sumChi2),
                    Long.toString(zeroExpected));
        }

        void readFields(String[] fields) {
            points = Long.parseLong(fields[0]);
            sumX = Double.parseDouble(fields[1]);
            sumY = Double.parseDouble(fields[2]);
            sumX2 = Double.parseDouble(fields[3]);
            sumY2 = Double.parseDouble(fields[4]);
            sumXY = Double.parseDouble(fields[5]);
            sumChi2 = Double.parseDouble(fields[6]);
            zeroExpected = Long.parseLong(fields[7]);
        }

        String toSummary() {
            double n = points;
            double slope = Double.NaN;
            double intercept = Double.NaN;
            double r2 = Double.NaN;
            double meanExpected = Double.NaN;
            if (points > 0) {
                meanExpected = sumX / n;
            }
            double denomX = n * sumX2 - sumX * sumX;
            if (points > 1 && denomX > 0.0) {
                double numerator = n * sumXY - sumX * sumY;
                slope = numerator / denomX;
                intercept = (sumY - slope * sumX) / n;
                double denomY = n * sumY2 - sumY * sumY;
                double r2denom = denomX * denomY;
                if (r2denom > 0.0) {
                    r2 = numerator * numerator / r2denom;
                }
            }
            double dof = Math.max(points - 2.0, 1.0);
            double chi2PerDf = sumChi2 / dof;
            return String.join(VALUE_SEPARATOR,
                    Long.toString(points),
                    Double.toString(slope),
                    Double.toString(intercept),
                    Double.toString(r2),
                    Double.toString(sumChi2),
                    Double.toString(chi2PerDf),
                    Double.toString(meanExpected),
                    Long.toString(zeroExpected));
        }
    }

    private static final class Outlier implements Comparable<Outlier> {
        private final double score;
        private final String fields;

        Outlier(double score, String fields) {
            this.score = score;
            this.fields = fields;
        }

        String toLine() {
            return fields + VALUE_SEPARATOR + Double.toString(score);
        }

        @Override
        public int compareTo(Outlier other) {
            return Double.compare(score, other.score);
        }
    }

    public static final class AggregateMapper extends Mapper<LongWritable, Text, Text, Text> {
        private final Map<String, Long> nodeCounts = new HashMap<>();
        private final Accumulator accumulator = new Accumulator();
        private final PriorityQueue<Outlier> outliers = new PriorityQueue<>();
        private long totalOccurrences;
        private int topK;

        @Override
        protected void setup(Context context) throws IOException {
            Configuration conf = context.getConfiguration();
            totalOccurrences = conf.getLong(NALL_KEY, MIN_TOTAL_OCCURRENCES);
            topK = Config.statsTopK(conf);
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
            long observed = Long.parseLong(columns[1]);
            long winU = Long.parseLong(columns[2]);
            long winV = Long.parseLong(columns[3]);
            double expected = (double) countU * (double) countV / (double) totalOccurrences;
            if (expected <= 0.0) {
                context.getCounter(Counters.ZERO_EXPECTED).increment(1L);
            }
            accumulator.add(expected, observed);
            double score = Math.abs((double) observed - expected);
            if (outliers.size() < topK || score > outliers.peek().score) {
                String line = String.join(PAIR_SEPARATOR, pair[0], pair[1],
                        Long.toString(observed), Long.toString(winU), Long.toString(winV),
                        Long.toString(countU), Long.toString(countV), Double.toString(expected));
                outliers.offer(new Outlier(score, line));
                if (outliers.size() > topK) {
                    outliers.poll();
                }
            }
        }

        @Override
        protected void cleanup(Context context) throws IOException, InterruptedException {
            if (accumulator.points > 0L) {
                context.write(new Text(SUMMARY_KEY), new Text(accumulator.toFields()));
            }
            while (!outliers.isEmpty()) {
                context.write(new Text(OUTLIER_KEY), new Text(outliers.poll().toLine()));
            }
        }
    }

    public static final class AggregateReducer extends Reducer<Text, Text, Text, Text> {
        private final Accumulator total = new Accumulator();
        private final PriorityQueue<Outlier> outliers = new PriorityQueue<>();
        private int topK;
        private long totalOccurrences;

        @Override
        protected void setup(Context context) {
            Configuration conf = context.getConfiguration();
            topK = Config.statsTopK(conf);
            totalOccurrences = conf.getLong(NALL_KEY, MIN_TOTAL_OCCURRENCES);
        }

        @Override
        protected void reduce(Text key, Iterable<Text> values, Context context)
                throws IOException, InterruptedException {
            String name = key.toString();
            if (SUMMARY_KEY.equals(name)) {
                Accumulator partial = new Accumulator();
                for (Text value : values) {
                    partial.readFields(value.toString().split(VALUE_SEPARATOR, -1));
                    total.merge(partial);
                }
            } else if (OUTLIER_KEY.equals(name)) {
                for (Text value : values) {
                    String line = value.toString();
                    int index = line.lastIndexOf(VALUE_SEPARATOR);
                    if (index < 0) {
                        continue;
                    }
                    double score = Double.parseDouble(line.substring(index + 1));
                    outliers.offer(new Outlier(score, line.substring(0, index)));
                    if (outliers.size() > topK) {
                        outliers.poll();
                    }
                }
            }
        }

        @Override
        protected void cleanup(Context context) throws IOException, InterruptedException {
            if (total.points > 0L) {
                context.write(new Text(SUMMARY_LABEL),
                        new Text(Long.toString(totalOccurrences) + VALUE_SEPARATOR + total.toSummary()));
                context.getCounter(Counters.SUMMARY_ROWS).increment(1L);
            }
            while (!outliers.isEmpty()) {
                context.write(new Text(OUTLIER_LABEL), new Text(outliers.poll().toLine()));
                context.getCounter(Counters.OUTLIER_ROWS).increment(1L);
            }
        }
    }

    @Override
    public int run(String[] args) throws Exception {
        if (args.length < 4) {
            System.err.println("Usage: stats-agg <nodesDir> <edgesDir> <output> <cacheFile>");
            return 2;
        }
        Configuration conf = getConf();
        Path nodesDir = new Path(args[0]);
        Path edgesDir = new Path(args[1]);
        Path output = new Path(args[2]);
        Path cacheFile = new Path(args[3]);
        long total = NodeCache.mergeNodes(conf, nodesDir, cacheFile);
        conf.setLong(NALL_KEY, Math.max(total, MIN_TOTAL_OCCURRENCES));
        conf.setInt("mapreduce.task.timeout", conf.getInt("mapreduce.task.timeout", 3_600_000));
        Job job = Job.getInstance(conf, "ple-stats-aggregate");
        job.setJarByClass(AggregateStatsJob.class);
        job.setMapperClass(AggregateMapper.class);
        job.setReducerClass(AggregateReducer.class);
        job.setNumReduceTasks(1);
        job.setMapOutputKeyClass(Text.class);
        job.setMapOutputValueClass(Text.class);
        job.setOutputKeyClass(Text.class);
        job.setOutputValueClass(Text.class);
        job.addCacheFile(new URI(cacheFile.toUri().toString() + CACHE_LINK));
        FileInputFormat.addInputPath(job, edgesDir);
        FileOutputFormat.setOutputPath(job, output);
        JobUtil.configureMapOutputCompression(job, conf);
        return job.waitForCompletion(true) ? 0 : 1;
    }

    public static void main(String[] args) throws Exception {
        System.exit(ToolRunner.run(new AggregateStatsJob(), args));
    }
}
