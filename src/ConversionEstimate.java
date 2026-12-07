package io.github.tommilin.bookconverter;

final class ConversionEstimate {
    static long initial(long bytes, String input, String output) {
        double mib = Math.max(0, bytes) / (1024.0 * 1024.0);
        double inputCost = input.equals(".pdf") ? 3 : input.equals(".docx") || input.equals(".odt") ? 1.5 : 1;
        double outputCost = output.equals(".mobi") || output.equals(".azw3") ? 1.5 : 1;
        return (long)(15000 + mib * 5000 * inputCost * outputCost);
    }

    static String remaining(long elapsed, long expected, double fraction) {
        double estimate = expected;
        if (fraction >= 0.1 && fraction < 0.98) {
            double measured = elapsed / fraction;
            estimate = 0.6 * expected + 0.4 * measured;
        }
        double left = Math.max(3000, estimate - elapsed);
        long low = Math.max(1, (long)(left * 0.6 / 1000));
        long high = Math.max(low + 3, (long)Math.ceil(left * 1.6 / 1000));
        return "About " + low + "–" + high + " s left";
    }
}
