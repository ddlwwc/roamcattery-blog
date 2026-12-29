package com.roamcattery.blog.site;

import java.util.List;

public class ArchiveYear {

    private final int year;
    private final List<ArchiveMonth> months;

    public ArchiveYear(int year, List<ArchiveMonth> months) {
        this.year = year;
        this.months = months;
    }

    public int getYear() {
        return year;
    }

    public List<ArchiveMonth> getMonths() {
        return months;
    }

    public int getCount() {
        int count = 0;
        for (ArchiveMonth month : months) {
            count += month.getPosts().size();
        }
        return count;
    }
}
