package com.template.batch.job.trade;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 거래내역 파일 폴더 설정 (batch.trade.file.*).
 * Job 은 실행 시점에 이 값을 읽는다 — 테스트에서 임시 폴더로 바꿀 수 있도록 빈 생성 시점에 경로를 고정하지 않는다.
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "batch.trade.file")
public class TradeFileProperties {

  /** 추출 결과 폴더 */
  private Path exportDir = Paths.get("./data/trade/export");
  /** 덮어쓰기 전 기존 파일 백업 폴더 (추출·적재 공용) */
  private Path backupDir = Paths.get("./data/trade/backup");
  /** 받는 쪽이 파일을 받는 폴더 */
  private Path inboxDir = Paths.get("./data/trade/inbox");
  /** 받는 쪽이 검증·적재하는 동안 파일을 고정해 두는 폴더 ({work-dir}/{yyyyMMdd}/) */
  private Path workDir = Paths.get("./data/trade/work");
}
