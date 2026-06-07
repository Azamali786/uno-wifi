!macro customInstall
  DetailPrint "Installing Android Build Dependencies (Java JDK 17 & Android SDK Tools)..."
  nsExec::ExecToLog 'powershell.exe -NoProfile -ExecutionPolicy Bypass -File "$INSTDIR\resources\app\scripts\install_deps.ps1"'
!macroend
