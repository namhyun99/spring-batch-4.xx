package com.template.batch.job.dormant.partition;

import org.junit.jupiter.api.Test;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.JobParametersInvalidException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * baseDate 필수·형식, gridSize 1~8 (Long 또는 숫자 문자열) 검증.
 */
class DormantPartitionParametersValidatorTest {

  private final DormantPartitionParametersValidator validator = new DormantPartitionParametersValidator();

  @Test
  void validator_missingBaseDate_rejected() {
    JobParameters params = new JobParametersBuilder().addLong("gridSize", 4L).toJobParameters();

    assertThatThrownBy(() -> validator.validate(params))
            .isInstanceOf(JobParametersInvalidException.class)
            .hasMessageContaining("baseDate");
  }

  @Test
  void validator_badBaseDate_rejected() {
    assertThatThrownBy(() -> validator.validate(base("2027/01/01").toJobParameters()))
            .isInstanceOf(JobParametersInvalidException.class)
            .hasMessageContaining("baseDate");
  }

  @Test
  void validator_gridSizeOutOfRange_rejected() {
    assertThatThrownBy(() -> validator.validate(base("2027-01-01").addLong("gridSize", 0L).toJobParameters()))
            .isInstanceOf(JobParametersInvalidException.class)
            .hasMessageContaining("gridSize");
    assertThatThrownBy(() -> validator.validate(base("2027-01-01").addLong("gridSize", 9L).toJobParameters()))
            .isInstanceOf(JobParametersInvalidException.class)
            .hasMessageContaining("gridSize");
  }

  @Test
  void validator_gridSizeAsString_accepted() {
    JobParameters params = base("2027-01-01").addString("gridSize", "4").toJobParameters();

    assertThatCode(() -> validator.validate(params)).doesNotThrowAnyException();
    assertThat(DormantPartitionParametersValidator.gridSizeOf(params)).isEqualTo(4);
  }

  @Test
  void validator_gridSizeAsString_nonNumeric_rejected() {
    assertThatThrownBy(() -> validator.validate(base("2027-01-01").addString("gridSize", "abc").toJobParameters()))
            .isInstanceOf(JobParametersInvalidException.class)
            .hasMessageContaining("gridSize");
  }

  @Test
  void validator_gridSizeAbsent_defaults4() {
    JobParameters params = base("2027-01-01").toJobParameters();

    assertThatCode(() -> validator.validate(params)).doesNotThrowAnyException();
    assertThat(DormantPartitionParametersValidator.gridSizeOf(params)).isEqualTo(4);
  }

  private JobParametersBuilder base(String baseDate) {
    return new JobParametersBuilder().addString("baseDate", baseDate);
  }
}
