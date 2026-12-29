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
!define MUI_WELCOMEPAGE_TEXT "安装产品仓库管理系统到本机。$\r$\n$\r$\n安装包已包含后端程序、Web 前端、Java 运行时和 Node 运行时；还需要本机已安装并能够启动 Docker Desktop，用于运行本产品的 PostgreSQL 与 Redis。$\r$\n$\r$\n覆盖安装会保留现有配置、上传素材、Goods 目录、日志和数据库卷。"
!define MUI_FINISHPAGE_TITLE "安装完成"
!define MUI_FINISHPAGE_TEXT "产品仓库管理系统 ${VERSION} 已安装。$\r$\n$\r$\n请确认 Docker Desktop 正在运行，然后勾选下方选项启动程序。首次启动会生成随机密钥并初始化数据库，可能需要一分钟。$\r$\n$\r$\n默认访问地址：http://127.0.0.1:5173/$\r$\n数据目录：$INSTDIR\data"
!define MUI_FINISHPAGE_RUN "$INSTDIR\ProductWarehouse.exe"
!define MUI_FINISHPAGE_RUN_TEXT "启动产品仓库（需 Docker Desktop 可用）"
!define MUI_FINISHPAGE_SHOWREADME "$INSTDIR\README-INSTALL.txt"
!define MUI_FINISHPAGE_SHOWREADME_TEXT "查看安装与运维说明"
!define MUI_FINISHPAGE_SHOWREADME_NOTCHECKED
!define MUI_FINISHPAGE_NOREBOOTSUPPORT

!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH

!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES

!insertmacro MUI_LANGUAGE "SimpChinese"

Var PurgeData

Function .onInit
  ; Shared-install guard is intentionally simple: per-user default avoids UAC.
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

  ; An overlay install replaces code only. Stop the previously installed
  ; processes before touching locked executables/jars; never stop unrelated PIDs.
  IfFileExists "$INSTDIR\scripts\one-click-start.ps1" 0 noOldStop
    DetailPrint "正在停止旧版本后台服务..."
    nsExec::ExecToLog '"$SYSDIR\WindowsPowerShell\v1.0\powershell.exe" -NoLogo -NoProfile -ExecutionPolicy Bypass -File "$INSTDIR\scripts\one-click-start.ps1" -Stop -NoPause'
    Pop $0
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
