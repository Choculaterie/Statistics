package com.choculaterie.statistics;

final class HitBox {
    static boolean contains(int left, int top, int width, int height, double x, double y) {
        return x >= left && x < left + width && y >= top && y < top + height;
    }
}
