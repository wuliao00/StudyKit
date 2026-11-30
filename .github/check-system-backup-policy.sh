#!/usr/bin/env bash
# StudyKit 的严格本地隐私闸门：系统自动备份 / 云备份 / 系统设备迁移必须整体关闭。
#
# 为什么要有这个脚本而不是只靠人看 manifest：
# 1) allowBackup=true + “只排除 database、保留错题图片”的旧规则会制造一个**半份备份**：
#    用户以为云上有退路，恢复时却发现库不在；这比完全没有备份更伤人。
# 2) manifest 的属性、res/xml 的规则文件、以及“以后有人手滑加回来”是三个不同的地方，
#    本脚本一次全查，CI 每次 push/PR 都跑。
#
# 退出码 0 = 策略成立；非 0 = 打印 ::error:: 并失败（GitHub Actions 会显示在 PR 上）。
set -euo pipefail

manifest="app/src/main/AndroidManifest.xml"
xml_dir="app/src/main/res/xml"

fail() {
  echo "::error::$*" >&2
  exit 1
}

[ -f "$manifest" ] || fail "找不到 $manifest（脚本必须从仓库根目录运行）"

if ! grep -Eq 'android:allowBackup="false"' "$manifest"; then
  fail "AndroidManifest 必须显式写 android:allowBackup=\"false\"（严格本地隐私，不走系统自动/云备份）"
fi
if grep -Eq 'android:allowBackup="true"' "$manifest"; then
  fail "AndroidManifest 仍出现 allowBackup=\"true\""
fi

if grep -Eq 'android:(fullBackupContent|dataExtractionRules)=' "$manifest"; then
  fail "关闭系统备份后不得再配置 fullBackupContent / dataExtractionRules（否则等于宣布存在系统备份语义）"
fi

if [ -d "$xml_dir" ]; then
  if grep -RIlE '<full-backup-content|<data-extraction-rules' "$xml_dir" >/dev/null 2>&1; then
    fail "$xml_dir 里还留着 full-backup-content / data-extraction-rules 规则文件；请删除，避免被重新引用时误读"
  fi
  if grep -RIlE '<exclude[[:space:]]+domain="database"' "$xml_dir" >/dev/null 2>&1; then
    fail "$xml_dir 里还有“只排除 database”的备份规则：这正是只备份图片的半份备份语义"
  fi
fi

echo "OK: allowBackup=false；无 fullBackupContent/dataExtractionRules；res/xml 无备份规则文件"
