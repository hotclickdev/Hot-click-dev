package com.hotclick.dto;

import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/** QA P2-13: el timestamp de la API debe incluir el offset de zona horaria (Costa Rica, -06:00). */
class ResponseDTOTimestampTest {

    @Test
    void successIncluyeOffsetDeZonaHoraria() {
        OffsetDateTime t = OffsetDateTime.parse(ResponseDTO.success("ok", null).getTimestamp());
        assertThat(t.getOffset()).isEqualTo(ZoneOffset.ofHours(-6));
    }

    @Test
    void errorIncluyeOffsetDeZonaHoraria() {
        assertThat(OffsetDateTime.parse(ResponseDTO.error("x").getTimestamp()).getOffset()).isEqualTo(ZoneOffset.ofHours(-6));
        assertThat(OffsetDateTime.parse(ResponseDTO.error("x", "d").getTimestamp()).getOffset()).isEqualTo(ZoneOffset.ofHours(-6));
    }
}
