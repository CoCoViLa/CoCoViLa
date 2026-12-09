class Scale {
    /*@ specification Scale {
        int in, factor, out;
        in, factor -> out {scale};
    }@*/

    int scale(int in, int factor) {
        return in * factor;
    }
}
