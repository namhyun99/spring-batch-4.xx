package com.template.batch.entity.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;

@Getter
@RequiredArgsConstructor
public enum BatchJobType {
  TEMPLATE ("TP"),
  DORMANT ("DM"),   // 휴면 회원 처리
  DORMANT_PARTITION ("DP"),   // 휴면 회원 처리 (파티셔닝)
  TRADE_EXPORT ("TE"),  // 거래내역 일마감 파일 추출
  TRADE_LOAD ("TL"),    // 거래내역 일마감 파일 적재
  ;

  private final String code;


  public static BatchJobType find(String code){
    return Arrays.stream(BatchJobType.values())
            .filter(a -> a.getCode().equals(code))
            .findFirst()
            .orElse(null);
  }
}
