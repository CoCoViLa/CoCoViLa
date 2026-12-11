class Mixer {
    /*@ specification Mixer {
        double in, out;
        float gain;
        float[] weights;
        long offset;
        in, gain, weights, offset -> out {mix};
    }@*/
    double mix(double in, float gain, float[] weights, long offset) {
        double sum = 0;
        for (float weight : weights) {
            sum += weight;
        }
        return in * gain * sum + offset;
    }
}
