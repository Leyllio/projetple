package ple.graph;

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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import ple.common.Archetypes;
import ple.common.Config;
import ple.common.CountsWritable;
import ple.common.GameRecord;
import ple.common.JobUtil;

/**
 * Partie II : construction des nœuds (archétypes) et des arêtes (paires d'archétypes).
 *
 * <p>Les mappers agrègent localement les occurrences dans une mémoire bornée, puis le
 * reducer somme les compteurs et les victoires. Les arêtes sont stockées sous forme
 * canonique afin que (u,v) et (v,u) désignent la même paire.</p>
 */
public final class GraphJob extends Configured implements Tool {
    private static final String PAIR_SEPARATOR = ";";

    public GraphJob() {
    }

    public GraphJob(Configuration conf) {
        super(conf);
    }

    public enum Counters {
        INVALID_RECORD,
        NODE_EMISSIONS,
        EDGE_EMISSIONS
    }

    private abstract static class ArchetypeMapper extends Mapper<LongWritable, Text, Text, CountsWritable> {
        private final Map<String, long[]> buffer = new HashMap<>();
        protected int[] sizes;
        protected boolean hex;
        private int maxBufferEntries;

        @Override
        protected void setup(Context context) {
            Configuration conf = context.getConfiguration();
            sizes = Config.archetypeSizes(conf);
            hex = Config.archetypeHex(conf);
            maxBufferEntries = Config.graphCombineEntries(conf);
        }

        protected List<String> archetypes(String deck) {
            return Archetypes.generate(deck, sizes, hex);
        }

        protected void bufferAdd(String key, long count, long winU, long winV, Context context)
                throws IOException, InterruptedException {
            long[] totals = buffer.get(key);
            if (totals == null) {
                totals = new long[3];
                buffer.put(key, totals);
            }
            totals[0] += count;
            totals[1] += winU;
            totals[2] += winV;
            if (buffer.size() >= maxBufferEntries) {
                flush(context);
            }
        }

        private void flush(Context context) throws IOException, InterruptedException {
            for (Map.Entry<String, long[]> entry : buffer.entrySet()) {
                long[] totals = entry.getValue();
                context.write(new Text(entry.getKey()),
                        new CountsWritable(totals[0], totals[1], totals[2]));
            }
            buffer.clear();
        }

        @Override
        protected void cleanup(Context context) throws IOException, InterruptedException {
            flush(context);
            super.cleanup(context);
        }
    }

    public static final class NodeMapper extends ArchetypeMapper {
        @Override
        protected void map(LongWritable key, Text value, Context context) throws IOException, InterruptedException {
            GameRecord record = GameRecord.fromLine(value.toString());
            if (record == null) {
                context.getCounter(Counters.INVALID_RECORD).increment(1L);
                return;
            }
            emitNodes(record.deckA(), record.winner() == GameRecord.WINNER_A, context);
            emitNodes(record.deckB(), record.winner() == GameRecord.WINNER_B, context);
        }

        private void emitNodes(String deck, boolean win, Context context)
                throws IOException, InterruptedException {
            for (String archetype : archetypes(deck)) {
                bufferAdd(archetype, 1L, win ? 1L : 0L, 0L, context);
                context.getCounter(Counters.NODE_EMISSIONS).increment(1L);
            }
        }
    }

    public static final class EdgeMapper extends ArchetypeMapper {
        @Override
        protected void map(LongWritable key, Text value, Context context) throws IOException, InterruptedException {
            GameRecord record = GameRecord.fromLine(value.toString());
            if (record == null) {
                context.getCounter(Counters.INVALID_RECORD).increment(1L);
                return;
            }
            List<String> first = archetypes(record.deckA());
            List<String> second = archetypes(record.deckB());
            for (String a : first) {
                for (String b : second) {
                    emitEdge(record, a, b, context);
                }
            }
        }

        private void emitEdge(GameRecord record, String a, String b, Context context)
                throws IOException, InterruptedException {
            String u = Archetypes.canonical(a, b);
            String v = u.equals(a) ? b : a;
            long winU = 0L;
            long winV = 0L;
            if (record.winner() == GameRecord.WINNER_A) {
                if (a.equals(u)) {
                    winU = 1L;
                } else {
                    winV = 1L;
                }
            } else if (record.winner() == GameRecord.WINNER_B) {
                if (b.equals(u)) {
                    winU = 1L;
                } else {
                    winV = 1L;
                }
            }
            bufferAdd(u + PAIR_SEPARATOR + v, 1L, winU, winV, context);
            context.getCounter(Counters.EDGE_EMISSIONS).increment(1L);
        }
    }

    public static final class SumCombiner extends Reducer<Text, CountsWritable, Text, CountsWritable> {
        @Override
        protected void reduce(Text key, Iterable<CountsWritable> values, Context context)
                throws IOException, InterruptedException {
            context.write(key, sumCounts(values));
        }
    }

    public static final class SumReducer extends Reducer<Text, CountsWritable, Text, Text> {
        @Override
        protected void reduce(Text key, Iterable<CountsWritable> values, Context context)
                throws IOException, InterruptedException {
            context.write(key, new Text(sumCounts(values).toString()));
        }
    }

    private static CountsWritable sumCounts(Iterable<CountsWritable> values) {
        CountsWritable total = new CountsWritable();
        for (CountsWritable value : values) {
            total.add(value);
        }
        return total;
    }

    private Job createJob(Configuration conf, String name, Class<? extends Mapper> mapper, Path input, Path output)
            throws IOException {
        Job job = Job.getInstance(new Configuration(conf), name);
        job.setJarByClass(GraphJob.class);
        job.setMapperClass(mapper);
        job.setCombinerClass(SumCombiner.class);
        job.setReducerClass(SumReducer.class);
        job.setOutputKeyClass(Text.class);
        job.setOutputValueClass(Text.class);
        job.setMapOutputKeyClass(Text.class);
        job.setMapOutputValueClass(CountsWritable.class);
        FileInputFormat.addInputPath(job, input);
        FileOutputFormat.setOutputPath(job, output);
        JobUtil.configureReducers(job, conf, input);
        JobUtil.configureMapOutputCompression(job, conf);
        return job;
    }

    @Override
    public int run(String[] args) throws Exception {
        if (args.length < 3) {
            System.err.println("Usage: graph <cleanInput> <nodesOutput> <edgesOutput>");
            return 2;
        }
        Configuration conf = getConf();
        Job nodes = createJob(conf, "ple-graph-nodes", NodeMapper.class, new Path(args[0]), new Path(args[1]));
        Job edges = createJob(conf, "ple-graph-edges", EdgeMapper.class, new Path(args[0]), new Path(args[2]));
        nodes.submit();
        edges.submit();
        boolean nodesOk = nodes.waitForCompletion(true);
        boolean edgesOk = edges.waitForCompletion(true);
        return nodesOk && edgesOk ? 0 : 1;
    }

    public static void main(String[] args) throws Exception {
        System.exit(ToolRunner.run(new GraphJob(), args));
    }
}
