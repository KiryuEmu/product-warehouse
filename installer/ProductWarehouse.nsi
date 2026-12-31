Unicode true
!include "MUI2.nsh"
!include "LogicLib.nsh"
!include "FileFunc.nsh"

!ifndef VERSION
  !define VERSION "0.17.0"
!endif
!ifndef VI_VERSION
  !define VI_VERSION "0.17.0.0"
!endif
!ifndef STAGE_DIR
  !error "STAGE_DIR must be supplied by scripts/build-installer.ps1"
!endif
!ifndef OUTPUT_FILE
  !error "OUTPUT_FILE must be supplied by scripts/build-installer.ps1"
!endif
!ifndef ICON_FILE
  !define ICON_FILE "..\installer\assets\product-warehouse.ico"
!endif

!define APP_NAME "产品仓库管理系统"
!define APP_SHORT "产品仓库"
!define APP_ID "ProductWarehouse"
!define APP_PUBLISHER "Product Warehouse"
!define UNINSTALL_KEY "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP_ID}"

Name "${APP_NAME} ${VERSION}"
Caption "${APP_NAME} ${VERSION} 安装程序"
BrandingText "Product Warehouse ${VERSION}"
OutFile "${OUTPUT_FILE}"
InstallDir "$LOCALAPPDATA\Programs\ProductWarehouse"
InstallDirRegKey HKCU "Software\${APP_ID}" "InstallDir"
RequestExecutionLevel user
ShowInstDetails show
ShowUninstDetails show
SetCompressor /SOLID lzma
SetCompressorDictSize 64

VIProductVersion "${VI_VERSION}"
VIAddVersionKey /LANG=2052 "ProductName" "${APP_NAME}"
VIAddVersionKey /LANG=2052 "FileDescription" "${APP_NAME} 安装程序"
VIAddVersionKey /LANG=2052 "FileVersion" "${VERSION}"
VIAddVersionKey /LANG=2052 "ProductVersion" "${VERSION}"
VIAddVersionKey /LANG=2052 "CompanyName" "${APP_PUBLISHER}"
VIAddVersionKey /LANG=2052 "LegalCopyright" "Product Warehouse"

!define MUI_ICON "${ICON_FILE}"
!define MUI_UNICON "${ICON_FILE}"
!define MUI_ABORTWARNING
!define MUI_WELCOMEPAGE_TITLE "${APP_NAME} ${VERSION}"
!define MUI_WELCOMEPAGE_TEXT "安装产品仓库管理系统到本机。$\r$\n$\r$\n安装包已包含后端程序、Web 前端、Java 运行时和 Node 运行时。安装过程会自动准备 Windows 虚拟化功能、WSL 2 与 Docker Desktop；首次准备可能需要管理员确认，启用虚拟化功能后可能需要重启 Windows。$\r$\n$\r$\n若本机已有可用的 Docker Engine（Linux 容器）与 Compose v2，会直接复用，不会覆盖。$\r$\n$\r$\n覆盖安装会保留现有配置、上传素材、Goods 目录、日志和数据库卷。"
!define MUI_FINISHPAGE_TITLE "安装完成"
!define MUI_FINISHPAGE_TEXT "产品仓库管理系统 ${VERSION} 已安装，Windows 虚拟化、WSL 2 与 Docker 运行环境已就绪。$\r$\n$\r$\n勾选下方选项启动程序。首次启动会生成随机密钥并初始化数据库，可能需要一分钟。$\r$\n$\r$\n默认访问地址：http://127.0.0.1:5173/$\r$\n数据目录：$INSTDIR\data"
!define MUI_FINISHPAGE_RUN "$INSTDIR\ProductWarehouse.exe"
!define MUI_FINISHPAGE_RUN_TEXT "启动产品仓库"
!define MUI_FINISHPAGE_SHOWREADME "$INSTDIR\README-INSTALL.txt"
!define MUI_FINISHPAGE_SHOWREADME_TEXT "查看安装与运维说明"
!define MUI_FINISHPAGE_SHOWREADME_NOTCHECKED
!define MUI_FINISHPAGE_TEXT_REBOOT "Windows 虚拟化功能已启用，需要重启电脑才能继续。$\r$\n$\r$\n重启后启动产品仓库，程序会自动完成 WSL 2 与 Docker Desktop 准备并启动服务，无需重新安装。"
!define MUI_FINISHPAGE_TEXT_REBOOTNOW "立即重启电脑"
!define MUI_FINISHPAGE_TEXT_REBOOTLATER "稍后手动重启（重启后再启动产品仓库）"
!define MUI_FINISHPAGE_REBOOTLATER_DEFAULT

!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH

!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES

!insertmacro MUI_LANGUAGE "SimpChinese"

Var PurgeData
Var RuntimeSetupResult
Var SkipRuntime

Function .onInit
  ; Shared-install guard is intentionally simple: per-user default avoids UAC.
  StrCpy $SkipRuntime "0"
  ${GetParameters} $R0
  ${GetOptions} $R0 "/SKIPRUNTIME" $R1
  IfErrors +2
    StrCpy $SkipRuntime "1"
FunctionEnd

Function un.onInit
  StrCpy $PurgeData "0"
  ${GetParameters} $R0
  ${GetOptions} $R0 "/PURGEDATA=" $R1
  IfErrors +2
    StrCpy $PurgeData $R1
  ${If} $PurgeData != "1"
    StrCpy $PurgeData "0"
  ${EndIf}
  IfSilent unInitDone
  MessageBox MB_YESNO|MB_ICONEXCLAMATION|MB_DEFBUTTON2 "是否同时删除全部本地业务数据？$\r$\n$\r$\n选择“是”：删除 .env、上传素材、Goods 文件、日志，并删除本安装专属的 PostgreSQL / Redis 数据卷，操作不可恢复。$\r$\n选择“否”（推荐）：保留上述数据，便于以后重新安装恢复；程序文件、快捷方式和后台服务仍会卸载。" IDYES unPurge
  Goto unInitDone
unPurge:
  StrCpy $PurgeData "1"
unInitDone:
FunctionEnd

Section "产品仓库程序文件" SecCore
  SectionIn RO

  ; An overlay install replaces code only. Always use the new package's stop
  ; helper (not the bugs of an older installed script) and verify it really
  ; stopped java/node. If a same-user old service is elevated, the helper asks
  ; Windows for elevation and retries. Never proceed over locked files.
  IfFileExists "$INSTDIR\scripts\one-click-start.ps1" 0 noOldStop
    DetailPrint "正在停止旧版本后台服务..."
    InitPluginsDir
    File /oname=$PLUGINSDIR\stop-installed.ps1 "${STAGE_DIR}\scripts\stop-installed.ps1"
    nsExec::ExecToLog '"$SYSDIR\WindowsPowerShell\v1.0\powershell.exe" -NoLogo -NoProfile -ExecutionPolicy Bypass -File "$PLUGINSDIR\stop-installed.ps1" -InstallRoot "$INSTDIR"'
    Pop $0
    ${If} $0 != "0"
      DetailPrint "旧版本后台服务仍未停止（退出码 $0），本次安装已中止，原有程序文件未被覆盖。"
      SetErrorLevel 2
      IfSilent stopFailedSilent
      MessageBox MB_OK|MB_ICONSTOP "无法停止仍占用程序文件的旧版本后台服务（退出码 $0）。$\r$\n$\r$\n请在弹出管理员确认时选择“是”；若已取消，请重新运行安装程序并授权，或先退出产品仓库后再试。$\r$\n$\r$\n本次没有覆盖任何程序文件。详情：$INSTDIR\logs\pre-upgrade-stop.log"
      Abort
    ${EndIf}
  noOldStop:

  DetailPrint "正在更新程序文件（保留 .env、data、logs 与数据库卷）..."
  RMDir /r "$INSTDIR\app"
  RMDir /r "$INSTDIR\frontend"
  RMDir /r "$INSTDIR\runtime"
  RMDir /r "$INSTDIR\server"
  RMDir /r "$INSTDIR\scripts"

  SetOutPath "$INSTDIR"
  File /r "${STAGE_DIR}\*.*"
  WriteUninstaller "$INSTDIR\uninstall.exe"

  ; Start menu group.
  CreateDirectory "$SMPROGRAMS\${APP_NAME}"
  CreateShortCut "$SMPROGRAMS\${APP_NAME}\${APP_SHORT}.lnk" "$INSTDIR\ProductWarehouse.exe" "" "$INSTDIR\ProductWarehouse.exe" 0 SW_SHOWNORMAL "" "启动产品仓库管理系统"
  CreateShortCut "$SMPROGRAMS\${APP_NAME}\停止服务.lnk" "$INSTDIR\ProductWarehouse.exe" "-Stop" "$INSTDIR\ProductWarehouse.exe" 0 SW_SHOWNORMAL "" "停止产品仓库后台服务（数据库容器保持运行）"
  CreateShortCut "$SMPROGRAMS\${APP_NAME}\卸载${APP_SHORT}.lnk" "$INSTDIR\uninstall.exe" "" "$INSTDIR\uninstall.exe" 0 SW_SHOWNORMAL "" "卸载产品仓库管理系统"
  ; Desktop shortcut is convenient but not required for operation.
  CreateShortCut "$DESKTOP\${APP_SHORT}.lnk" "$INSTDIR\ProductWarehouse.exe" "" "$INSTDIR\ProductWarehouse.exe" 0 SW_SHOWNORMAL "" "启动产品仓库管理系统"
  CreateDirectory "$INSTDIR\data"
  CreateDirectory "$INSTDIR\data\uploads"
  CreateDirectory "$INSTDIR\data\Goods"
  CreateDirectory "$INSTDIR\logs"

  WriteRegStr HKCU "Software\${APP_ID}" "InstallDir" "$INSTDIR"
  WriteRegStr HKCU "Software\${APP_ID}" "Version" "${VERSION}"
  WriteRegStr HKCU "${UNINSTALL_KEY}" "DisplayName" "${APP_NAME}"
  WriteRegStr HKCU "${UNINSTALL_KEY}" "DisplayVersion" "${VERSION}"
  WriteRegStr HKCU "${UNINSTALL_KEY}" "Publisher" "${APP_PUBLISHER}"
  WriteRegStr HKCU "${UNINSTALL_KEY}" "InstallLocation" "$INSTDIR"
  WriteRegStr HKCU "${UNINSTALL_KEY}" "DisplayIcon" "$INSTDIR\ProductWarehouse.exe"
  WriteRegStr HKCU "${UNINSTALL_KEY}" "UninstallString" '"$INSTDIR\uninstall.exe"'
  WriteRegStr HKCU "${UNINSTALL_KEY}" "QuietUninstallString" '"$INSTDIR\uninstall.exe" /S'
  WriteRegDWORD HKCU "${UNINSTALL_KEY}" "NoModify" 1
  WriteRegDWORD HKCU "${UNINSTALL_KEY}" "NoRepair" 1
  WriteRegDWORD HKCU "${UNINSTALL_KEY}" "EstimatedSize" 450000

  ; First-install host preparation. Exit 0 means an existing compatible
  ; engine was reused or Docker Desktop is installed and answering. Exit 3010
  ; means Windows must restart before WSL 2 / Docker Desktop can be finalized.
  ; The launcher invokes the same idempotent helper again after login, so a
  ; restart, a cancelled UAC prompt, or an offline download can be resumed.
  StrCpy $RuntimeSetupResult "skipped"
  ${If} $SkipRuntime == "1"
    DetailPrint "已按 /SKIPRUNTIME 跳过虚拟机服务与 Docker Desktop 的准备。"
  ${Else}
    DetailPrint "正在准备 Windows 虚拟化功能、WSL 2 与 Docker 运行时（首次安装可能需要管理员确认或重启）..."
    nsExec::ExecToLog '"$SYSDIR\WindowsPowerShell\v1.0\powershell.exe" -NoLogo -NoProfile -ExecutionPolicy Bypass -File "$INSTDIR\scripts\setup-runtime.ps1" -EnsureReady -AcceptDockerLicense -LogPath "$INSTDIR\logs\setup-runtime.log"'
    Pop $RuntimeSetupResult
    ${If} $RuntimeSetupResult == "0"
      DetailPrint "运行环境准备完成：虚拟化/WSL 已就绪，Docker Engine 与 Compose v2 可用。"
      WriteRegDWORD HKCU "Software\${APP_ID}" "HostRuntimeReady" 1
      WriteRegDWORD HKCU "Software\${APP_ID}" "HostRuntimePendingRestart" 0
      WriteRegStr HKCU "Software\${APP_ID}" "HostRuntimePreparedVersion" "${VERSION}"
    ${ElseIf} $RuntimeSetupResult == "3010"
      DetailPrint "Windows 虚拟化功能已启用，需要重启电脑后才能继续 WSL 2 与 Docker Desktop 的准备。"
      WriteRegDWORD HKCU "Software\${APP_ID}" "HostRuntimeReady" 0
      WriteRegDWORD HKCU "Software\${APP_ID}" "HostRuntimePendingRestart" 1
      SetRebootFlag true
      SetErrorLevel 3010
      IfSilent +2
        MessageBox MB_OK|MB_ICONINFORMATION "Windows 虚拟化功能已启用，需要重启电脑。$\r$\n$\r$\n请选择立即重启，或在稍后手动重启后启动产品仓库。程序会自动继续准备 WSL 2 与 Docker Desktop，无需重新安装。"
    ${ElseIf} $RuntimeSetupResult == "5"
      DetailPrint "未授予管理员权限，暂时无法自动启用 Windows 功能或安装 Docker Desktop。"
      WriteRegDWORD HKCU "Software\${APP_ID}" "HostRuntimeReady" 0
      WriteRegDWORD HKCU "Software\${APP_ID}" "HostRuntimePendingRestart" 0
      SetErrorLevel 5
      IfSilent +2
        MessageBox MB_OK|MB_ICONEXCLAMATION "程序文件已安装，但运行环境准备尚未完成：管理员授权已取消。$\r$\n$\r$\n再次启动产品仓库并在提示时选择“是”，即可自动重试；也可手工安装 WSL 2 与 Docker Desktop。$\r$\n$\r$\n详情：$INSTDIR\logs\setup-runtime.log"
    ${Else}
      DetailPrint "运行环境未准备完成，退出码：$RuntimeSetupResult。详情见 logs\setup-runtime.log。"
      WriteRegDWORD HKCU "Software\${APP_ID}" "HostRuntimeReady" 0
      WriteRegDWORD HKCU "Software\${APP_ID}" "HostRuntimePendingRestart" 0
      SetErrorLevel 1
      IfSilent +2
        MessageBox MB_OK|MB_ICONEXCLAMATION "程序文件已安装，但运行环境准备未完成（退出码 $RuntimeSetupResult）。$\r$\n$\r$\n请查看 $INSTDIR\logs\setup-runtime.log，然后再次启动产品仓库或重新运行安装程序以自动重试。也可参照 README-INSTALL.txt 手工准备 WSL 2 与 Docker Desktop。"
    ${EndIf}
  ${EndIf}
  Goto runtimeSetupDone
stopFailedSilent:
  Abort
runtimeSetupDone:
SectionEnd

Section "Uninstall"
  ; Invoke the installed runtime first so background java/node and this
  ; installation's Compose project are handled before deleting program files.
  DetailPrint "正在停止后台服务并清理容器..."
  ${If} $PurgeData == "1"
    DetailPrint "已选择同时删除业务数据与数据库卷（不可恢复）。"
    nsExec::ExecToLog '"$SYSDIR\WindowsPowerShell\v1.0\powershell.exe" -NoLogo -NoProfile -ExecutionPolicy Bypass -File "$INSTDIR\scripts\one-click-start.ps1" -Uninstall -PurgeData -NoPause'
    Pop $0
  ${Else}
    DetailPrint "保留 .env、data、logs 和数据库卷，以便重新安装恢复数据。"
    nsExec::ExecToLog '"$SYSDIR\WindowsPowerShell\v1.0\powershell.exe" -NoLogo -NoProfile -ExecutionPolicy Bypass -File "$INSTDIR\scripts\one-click-start.ps1" -Uninstall -NoPause'
    Pop $0
  ${EndIf}

  Delete "$DESKTOP\${APP_SHORT}.lnk"
  Delete "$SMPROGRAMS\${APP_NAME}\${APP_SHORT}.lnk"
  Delete "$SMPROGRAMS\${APP_NAME}\停止服务.lnk"
  Delete "$SMPROGRAMS\${APP_NAME}\卸载${APP_SHORT}.lnk"
  RMDir "$SMPROGRAMS\${APP_NAME}"

  RMDir /r "$INSTDIR\app"
  RMDir /r "$INSTDIR\frontend"
  RMDir /r "$INSTDIR\runtime"
  RMDir /r "$INSTDIR\server"
  RMDir /r "$INSTDIR\scripts"
  Delete "$INSTDIR\ProductWarehouse.exe"
  Delete "$INSTDIR\VERSION"
  Delete "$INSTDIR\README-INSTALL.txt"
  Delete "$INSTDIR\THIRD-PARTY-NOTICES.txt"
  Delete "$INSTDIR\.env.example"
  Delete "$INSTDIR\uninstall.exe"

  ${If} $PurgeData == "1"
    RMDir /r "$INSTDIR\data"
    RMDir /r "$INSTDIR\logs"
    Delete "$INSTDIR\.env"
  ${EndIf}
  RMDir "$INSTDIR\data\uploads"
  RMDir "$INSTDIR\data\Goods"
  RMDir "$INSTDIR\data"
  RMDir "$INSTDIR\logs"
  RMDir "$INSTDIR"
  DeleteRegKey HKCU "${UNINSTALL_KEY}"
  DeleteRegKey HKCU "Software\${APP_ID}"
SectionEnd
