package ple;

import org.apache.hadoop.conf.Configured;
import org.apache.hadoop.fs.Path;
import org.apache.hadoop.util.Tool;
import org.apache.hadoop.util.ToolRunner;

import java.util.Arrays;

import ple.cleaning.CleaningJob;
import ple.graph.GraphJob;
import ple.stats.StatsJob;

public final class Main extends Configured implements Tool {
    @Override
    public int run(String[] args) throws Exception {
        if (args.length == 0) {
            usage();
            return 2;
        }
        String command = args[0];
        String[] rest = Arrays.copyOfRange(args, 1, args.length);
        switch (command) {
            case "clean":
                return ToolRunner.run(new CleaningJob(getConf()), rest);
            case "graph":
                return ToolRunner.run(new GraphJob(getConf()), rest);
            case "stats":
                return ToolRunner.run(new StatsJob(getConf()), rest);
            case "all":
                return runAll(rest);
            default:
                usage();
                return 2;
        }
    }

    private int runAll(String[] args) throws Exception {
        if (args.length != 2) {
            System.err.println("Usage: all <rawInput> <baseOutput>");
            return 2;
        }
        Path base = new Path(args[1]);
        String cleanTmp = new Path(base, "tmp-clean").toString();
        String gamesTmp = new Path(base, "tmp-games").toString();
        String clean = new Path(base, "clean").toString();
        String nodes = new Path(base, "nodes").toString();
        String edges = new Path(base, "edges").toString();
        String stats = new Path(base, "stats").toString();
        String cache = new Path(base, "cache/nodes.tsv").toString();
        int code = ToolRunner.run(new CleaningJob(getConf()),
                new String[]{args[0], cleanTmp, gamesTmp, clean});
        if (code != 0) {
            return code;
        }
        code = ToolRunner.run(new GraphJob(getConf()), new String[]{clean, nodes, edges});
        if (code != 0) {
            return code;
        }
        return ToolRunner.run(new StatsJob(getConf()), new String[]{nodes, edges, stats, cache});
    }

    private void usage() {
        System.err.println("Usage: ple.Main <clean|graph|stats|all> ...");
        System.err.println("  clean <rawInput> <temporaryLines> <temporaryGames> <output>");
        System.err.println("  graph <cleanInput> <nodesOutput> <edgesOutput>");
        System.err.println("  stats <nodesDir> <edgesDir> <output> <cacheFile>");
        System.err.println("  all <rawInput> <baseOutput>");
    }

    public static void main(String[] args) throws Exception {
        System.exit(ToolRunner.run(new Main(), args));
    }
}
