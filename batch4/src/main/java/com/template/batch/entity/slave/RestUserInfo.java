package com.template.batch.entity.slave;


import lombok.*;

import java.time.LocalDateTime;

@Getter
@Builder
@ToString
@AllArgsConstructor
@NoArgsConstructor
public class RestUserInfo {
  private String userId;
  private LocalDateTime createDate;
  private Long jobInstanceId;   // 적재한 JobInstance ID (휴면 Job FlagStep 연결 키)
}
