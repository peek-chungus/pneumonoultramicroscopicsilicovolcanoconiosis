; The installer for Windows. It goes into the player's own part of Windows, so it doesn't ask for an administrator.
;
;   makensis -DVERSION=0.1.0 -DFILES=<folder with Magma.exe, catalog.json, licenses.txt and client> -DOUT=Magma-Client-Setup.exe installer.nsi

Unicode true
SetCompressor /SOLID lzma
RequestExecutionLevel user
ManifestDPIAware true
ManifestSupportedOS Win10

!include MUI2.nsh
!include x64.nsh
!include WinVer.nsh
!include FileFunc.nsh

!define NAME "Magma Client"
!define PROGRAM "Magma.exe"
; The name of the launcher's kind of window, see src/window.rs.
!define WINDOW "Magma Client Launcher"
!define DATA "$LOCALAPPDATA\${NAME}"
!define ENTRY "Software\Microsoft\Windows\CurrentVersion\Uninstall\${NAME}"

Name "${NAME}"
OutFile "${OUT}"
InstallDir "$LOCALAPPDATA\Programs\${NAME}"
InstallDirRegKey HKCU "${ENTRY}" "InstallLocation"
BrandingText " "
AutoCloseWindow true
ShowInstDetails nevershow
ShowUninstDetails nevershow

VIProductVersion "${VERSION}.0"
VIAddVersionKey "ProductName" "${NAME}"
VIAddVersionKey "ProductVersion" "${VERSION}"
VIAddVersionKey "FileVersion" "${VERSION}"
VIAddVersionKey "FileDescription" "Installs ${NAME}"
VIAddVersionKey "LegalCopyright" ""

!define MUI_ICON "icon.ico"
!define MUI_UNICON "icon.ico"
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "English"

; Windows doesn't let anybody change a program that is running.
!macro CloseLauncher
	FindWindow $0 "${WINDOW}"
	${If} $0 <> 0
		SendMessage $0 ${WM_CLOSE} 0 0 /TIMEOUT=5000
	${EndIf}
	StrCpy $1 0
	${Do}
		${IfNot} ${FileExists} "$INSTDIR\${PROGRAM}"
			${ExitDo}
		${EndIf}
		ClearErrors
		FileOpen $2 "$INSTDIR\${PROGRAM}" a
		${IfNot} ${Errors}
			FileClose $2
			${ExitDo}
		${EndIf}
		IntOp $1 $1 + 1
		${If} $1 > 50
			StrCpy $1 0
			MessageBox MB_RETRYCANCEL|MB_ICONEXCLAMATION "The launcher is still open. Close it, then try again." /SD IDCANCEL IDRETRY +2
			Abort
		${EndIf}
		Sleep 200
	${Loop}
!macroend

Function .onInit
	${IfNot} ${RunningX64}
	${OrIfNot} ${AtLeastWin10}
		MessageBox MB_OK|MB_ICONSTOP "This needs Windows 10 or 11 with 64 bits." /SD IDOK
		SetErrorLevel 2
		Quit
	${EndIf}
FunctionEnd

Section
	!insertmacro CloseLauncher
	SetOutPath "$INSTDIR"
	; Our own mods have their version in the name, so old ones would pile up.
	RMDir /r "$INSTDIR\client"
	File /r "${FILES}\*"
	WriteUninstaller "$INSTDIR\Uninstall.exe"

	CreateShortcut "$SMPROGRAMS\${NAME}.lnk" "$INSTDIR\${PROGRAM}"
	; Only the first time, so that it doesn't come back with every update after somebody took it away.
	ReadRegStr $0 HKCU "${ENTRY}" "DisplayVersion"
	${If} $0 == ""
		CreateShortcut "$DESKTOP\${NAME}.lnk" "$INSTDIR\${PROGRAM}"
	${EndIf}

	WriteRegStr HKCU "${ENTRY}" "DisplayName" "${NAME}"
	WriteRegStr HKCU "${ENTRY}" "DisplayVersion" "${VERSION}"
	WriteRegStr HKCU "${ENTRY}" "DisplayIcon" "$INSTDIR\${PROGRAM}"
	WriteRegStr HKCU "${ENTRY}" "Publisher" "peek-chungus"
	WriteRegStr HKCU "${ENTRY}" "URLInfoAbout" "https://github.com/peek-chungus/magma-client"
	WriteRegStr HKCU "${ENTRY}" "InstallLocation" "$INSTDIR"
	WriteRegStr HKCU "${ENTRY}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
	WriteRegStr HKCU "${ENTRY}" "QuietUninstallString" '"$INSTDIR\Uninstall.exe" /S'
	WriteRegDWORD HKCU "${ENTRY}" "NoModify" 1
	WriteRegDWORD HKCU "${ENTRY}" "NoRepair" 1
	${GetSize} "$INSTDIR" "/S=0K" $0 $1 $2
	WriteRegDWORD HKCU "${ENTRY}" "EstimatedSize" $0
SectionEnd

Function .onInstSuccess
	${IfNot} ${Silent}
		Exec '"$INSTDIR\${PROGRAM}"'
	${EndIf}
FunctionEnd

Section Uninstall
	!insertmacro CloseLauncher
	Delete "$SMPROGRAMS\${NAME}.lnk"
	Delete "$DESKTOP\${NAME}.lnk"
	; Only what came with the installer, in case somebody keeps files of their own there.
	Delete "$INSTDIR\${PROGRAM}"
	Delete "$INSTDIR\WebView2Loader.dll"
	Delete "$INSTDIR\catalog.json"
	Delete "$INSTDIR\licenses.txt"
	RMDir /r "$INSTDIR\client"
	Delete "$INSTDIR\Uninstall.exe"
	RMDir "$INSTDIR"
	DeleteRegKey HKCU "${ENTRY}"
	; What the launcher can make again at any time. Worlds, mods and settings stay.
	RMDir /r "${DATA}\web"
	RMDir /r "${DATA}\downloads"
SectionEnd

Function un.onUninstSuccess
	${If} ${FileExists} "${DATA}\*"
		MessageBox MB_YESNO|MB_ICONQUESTION|MB_DEFBUTTON2 "The launcher is gone. Your worlds, mods and settings are still there, in$\n${DATA}$\n$\nDo you want to open that folder, for example to delete it?" /SD IDNO IDNO +2
		ExecShell "open" "${DATA}"
	${EndIf}
FunctionEnd
