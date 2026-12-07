package io.github.tommilin.bookconverter;
public final class EstimateTest {
    public static void main(String[] args) {
        long first = ConversionEstimate.initial(700000, ".epub", ".mobi");
        if (first <= 0 || !ConversionEstimate.remaining(0, first, 0).contains("s left"))
            throw new AssertionError("First conversion has no ETA");
        if (ConversionEstimate.initial(20000000, ".pdf", ".mobi") <= first)
            throw new AssertionError("Size/format not reflected");
        for (long spent : new long[]{0,1000,20000,200000}) {
            String label = ConversionEstimate.remaining(spent, first, 0.5);
            if (label.contains("-") || !label.startsWith("About ")) throw new AssertionError(label);
        }
        System.out.println("First-run ETA, size/format scaling and overrunning estimates passed.");
    }
}
