package com.template.batch.entity.master;


import lombok.*;

import java.time.LocalDateTime;

@Getter
@Builder
@ToString
@AllArgsConstructor
@NoArgsConstructor
public class UserInfo {
  private String userId;
  private String restFlag;
  private LocalDateTime createDate;
  private LocalDateTime lastLoginDate;   // 마지막 로그인 일시 (휴면 판정 기준)
}
