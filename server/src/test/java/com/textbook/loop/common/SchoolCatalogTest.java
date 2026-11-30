package com.textbook.loop.common;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 学校字典与年级区间规则：本科四年制可选当年及前三年，专科三年制可选当年及前两年。
 */
class SchoolCatalogTest {

    @Test
    void undergraduateKeepsFourGrades() {
        List<String> years = SchoolCatalog.gradeYears(4, 2026);

        assertThat(years).containsExactly("2026", "2025", "2024", "2023");
        assertThat(SchoolCatalog.gradeLabels(4, 2026))
                .containsExactly("2026级", "2025级", "2024级", "2023级");
    }

    @Test
    void juniorKeepsThreeGrades() {
        assertThat(SchoolCatalog.gradeYears(SchoolCatalog.yearSpan("JUNIOR"), 2026))
                .containsExactly("2026", "2025", "2024");
        assertThat(SchoolCatalog.yearSpan("UNDERGRADUATE")).isEqualTo(4);
        assertThat(SchoolCatalog.levelLabel("JUNIOR")).isEqualTo("专科三年制");
    }

    @Test
    void graduatedYearIsRejected() {
        assertThat(SchoolCatalog.validGrade("2022", 4, 2026)).isFalse();
        assertThat(SchoolCatalog.validGrade("2013", 4, 2026)).isFalse();
        assertThat(SchoolCatalog.validGrade("2023", 4, 2026)).isTrue();
    }

    @Test
    void futureYearIsRejected() {
        assertThat(SchoolCatalog.validGrade("2027", 4, 2026)).isFalse();
    }

    @Test
    void gradeSuffixAndBlankAreNormalized() {
        assertThat(SchoolCatalog.normalizeGrade(" 2024级 ")).isEqualTo("2024");
        assertThat(SchoolCatalog.validGrade("2024级", 4, 2026)).isTrue();
        assertThat(SchoolCatalog.validGrade("", 4, 2026)).isTrue();
        assertThat(SchoolCatalog.validGrade(null, 4, 2026)).isTrue();
    }

    @Test
    void catalogCoversElevenCollegesAndFortyOneMajors() {
        int majors = SchoolCatalog.COLLEGES.stream().mapToInt(c -> c.majors().size()).sum();

        assertThat(SchoolCatalog.COLLEGES).hasSize(11);
        assertThat(majors).isEqualTo(41);
        assertThat(SchoolCatalog.COLLEGES.get(0).name()).isEqualTo("管理学院");
    }
}
