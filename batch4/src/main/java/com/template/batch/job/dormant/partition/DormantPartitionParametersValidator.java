package com.template.batch.job.dormant.partition;

import org.springframework.batch.core.JobParameter;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersInvalidException;
import org.springframework.batch.core.JobParametersValidator;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

import static com.template.batch.job.dormant.partition.DormantPartitionKeys.BASE_DATE;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.DEFAULT_GRID_SIZE;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.GRID_SIZE;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.MAX_GRID_SIZE;

/**
 * 파티션 Job 파라미터 검증.
 * - baseDate: 필수, yyyy-MM-dd
 * - gridSize: 선택(기본 4), 1 ~ 8. 명령줄 실행에서는 문자열로 들어오므로 Long 과 숫자 문자열을 모두 받는다.
 */
public class DormantPartitionParametersValidator implements JobParametersValidator {

  @Override
  public void validate(JobParameters parameters) throws JobParametersInvalidException {
    String baseDate = parameters.getString(BASE_DATE);
    if (baseDate == null) {
      throw new JobParametersInvalidException(BASE_DATE + " 파라미터가 없습니다.");
    }
    try {
      LocalDate.parse(baseDate);
    } catch (DateTimeParseException e) {
      throw new JobParametersInvalidException(BASE_DATE + " 형식이 yyyy-MM-dd 가 아닙니다: " + baseDate);
    }

    Long gridSize = rawGridSize(parameters);
    if (gridSize != null && (gridSize < 1 || gridSize > MAX_GRID_SIZE)) {
      throw new JobParametersInvalidException(GRID_SIZE + " 는 1 ~ " + MAX_GRID_SIZE + " 이어야 합니다: " + gridSize);
    }
  }

  /** 검증을 통과한 파라미터에서 gridSize 를 꺼낸다. 없으면 기본값. */
  public static int gridSizeOf(JobParameters parameters) {
    JobParameter parameter = parameters.getParameters().get(GRID_SIZE);
    return gridSizeOf(parameter == null ? null : parameter.getValue());
  }

  /** Job 파라미터 값 하나(`#{jobParameters['gridSize']}` 로 늦게 바인딩한 값)에서 gridSize 를 꺼낸다. 없으면 기본값. */
  public static int gridSizeOf(Object rawValue) {
    try {
      Long gridSize = toLong(rawValue);
      return gridSize == null ? DEFAULT_GRID_SIZE : gridSize.intValue();
    } catch (JobParametersInvalidException e) {
      throw new IllegalArgumentException(e.getMessage(), e);
    }
  }

  private static Long rawGridSize(JobParameters parameters) throws JobParametersInvalidException {
    JobParameter parameter = parameters.getParameters().get(GRID_SIZE);
    return toLong(parameter == null ? null : parameter.getValue());
  }

  private static Long toLong(Object value) throws JobParametersInvalidException {
    if (value == null) {
      return null;
    }
    if (value instanceof Long) {
      return (Long) value;
    }
    try {
      return Long.parseLong(value.toString().trim());
    } catch (NumberFormatException e) {
      throw new JobParametersInvalidException(GRID_SIZE + " 가 숫자가 아닙니다: " + value);
    }
  }
}
