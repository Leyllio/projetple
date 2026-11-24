package ple.common;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

import org.apache.hadoop.io.Writable;

public final class CountsWritable implements Writable {
    private long count;
    private long winU;
    private long winV;

    public CountsWritable() {
    }

    public CountsWritable(long count, long winU, long winV) {
        this.count = count;
        this.winU = winU;
        this.winV = winV;
    }

    public void add(CountsWritable other) {
        this.count += other.count;
        this.winU += other.winU;
        this.winV += other.winV;
    }

    public long count() {
        return count;
    }

    public long winU() {
        return winU;
    }

    public long winV() {
        return winV;
    }

    @Override
    public void write(DataOutput out) throws IOException {
        out.writeLong(count);
        out.writeLong(winU);
        out.writeLong(winV);
    }

    @Override
    public void readFields(DataInput in) throws IOException {
        count = in.readLong();
        winU = in.readLong();
        winV = in.readLong();
    }

    @Override
    public String toString() {
        return count + "\t" + winU + "\t" + winV;
    }
}
