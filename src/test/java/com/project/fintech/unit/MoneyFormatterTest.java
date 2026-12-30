package com.project.fintech.unit;

import com.project.fintech.entity.CurrencyCode;
import com.project.fintech.notification.MoneyFormatter;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class MoneyFormatterTest {

    @Test
    void formatsWithSymbolGroupingAndTwoDecimals() {
        assertThat(MoneyFormatter.format(new BigDecimal("5000"), CurrencyCode.INR)).isEqualTo("₹5,000.00");
        assertThat(MoneyFormatter.format(new BigDecimal("12.5"), CurrencyCode.USD)).isEqualTo("$12.50");
        assertThat(MoneyFormatter.format(new BigDecimal("1234567.89"), CurrencyCode.EUR)).isEqualTo("€1,234,567.89");
    }
}
