package com.example.scheduler.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.example.scheduler.dto.SggInfoDto;

class FilterSggTest {

    private static SggInfoDto sgg(String cd) {
        SggInfoDto d = new SggInfoDto();
        d.setSggCd(cd);
        return d;
    }

    private final List<SggInfoDto> all = List.of(sgg("11680"), sgg("29170"), sgg("46110"), sgg("41135"));

    @Test
    void 비우면_전국() {
        assertEquals(4, ApisDataSchedulerController.filterSgg(all, null).size());
        assertEquals(4, ApisDataSchedulerController.filterSgg(all, " ").size());
    }

    @Test
    void 앞자리로_고른다() {
        List<SggInfoDto> r = ApisDataSchedulerController.filterSgg(all, "29, 46");
        assertEquals(List.of("29170", "46110"), r.stream().map(SggInfoDto::getSggCd).toList());
        assertEquals(1, ApisDataSchedulerController.filterSgg(all, "11680").size());
        assertEquals(0, ApisDataSchedulerController.filterSgg(all, "99").size());
    }
}
