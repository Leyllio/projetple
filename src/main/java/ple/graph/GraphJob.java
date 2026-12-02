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
import java.util.List;

import ple.common.Archetypes;
import ple.common.Config;
import ple.common.CountsWritable;
import ple.common.GameRecord;
import ple.common.JobUtil;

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
        protected int[] sizes;
        protected boolean hex;

        @Override
        protected void setup(Context context) {
            Configuration conf = context.getConfiguration();
            sizes = Config.archetypeSizes(conf);
            hex = Config.archetypeHex(conf);
        }

        protected List<String> archetypes(String deck) {
            return Archetypes.generate(deck, sizes, hex);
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
                context.write(new Text(archetype), new CountsWritable(1L, win ? 1L : 0L, 0L));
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
            context.write(new Text(u + PAIR_SEPARATOR + v), new CountsWritable(1L, winU, winV));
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
