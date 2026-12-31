package com.hotclick.controller.spa;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SpaSeoSupportEscJsonTest {

    @Test
    void elTextoNoCierraElBloqueScript() {
        assertThat(SpaSeoSupport.escJson("</script><b>x"))
                .doesNotContain("<")
                .isEqualTo("\\u003c/script>\\u003cb>x");
    }
}
