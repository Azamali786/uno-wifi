const { app, BrowserWindow, ipcMain } = require('electron')
const path = require('path')
const fs = require('fs')
const { exec } = require('child_process')

let mainWindow;

function createWindow () {
  mainWindow = new BrowserWindow({
    width: 900,
    height: 700,
    backgroundColor: '#0f172a',
    webPreferences: {
      nodeIntegration: true,
      contextIsolation: false
    }
  })

  mainWindow.loadFile('index.html')
  mainWindow.setMenuBarVisibility(false)
}

app.whenReady().then(() => {
  createWindow()
})

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') app.quit()
})

ipcMain.on('build-apk', (event, configData) => {
  const sourceAndroidDir = path.join(__dirname, 'android_project')
  const workspaceDir = path.join(app.getPath('userData'), 'android_build_workspace')
  
  event.reply('build-status', { step: 'init', message: 'Preparing writable build workspace...', status: 'info' })
  
  try {
    if (!fs.existsSync(workspaceDir)) {
      fs.mkdirSync(workspaceDir, { recursive: true })
    }
    fs.cpSync(sourceAndroidDir, workspaceDir, {
      recursive: true,
      filter: (src, dest) => {
        const base = path.basename(src)
        if (base === '.gradle' || base === 'build' || base === '.idea' || base === '.kotlin') {
          return false
        }
        return true
      }
    })
  } catch (err) {
    event.reply('build-status', { step: 'error', message: `Failed to prepare workspace: ${err.message}`, status: 'error' })
    return
  }

  const resDir = path.join(workspaceDir, 'app', 'src', 'main', 'res')
  const assetsDir = path.join(workspaceDir, 'app', 'src', 'main', 'assets')
  const configPath = path.join(assetsDir, 'config.json')

  // 1. Process App Icon and Branding Assets
  try {
    if (configData.logo_base64) {
      try {
        const base64Data = configData.logo_base64.replace(/^data:image\/\w+;base64,/, "");
        const buffer = Buffer.from(base64Data, 'base64');
        
        // Copy to assets for runtime UI
        fs.writeFileSync(path.join(assetsDir, 'logo.png'), buffer)
        configData.has_custom_logo = true

        // Overwrite app icons (legacy mipmap)
        const mipmapFolders = fs.readdirSync(resDir).filter(f => f.startsWith('mipmap-'))
        mipmapFolders.forEach(folder => {
          const folderPath = path.join(resDir, folder)
          if (fs.existsSync(folderPath)) {
            // Find and delete any existing ic_launcher or ic_launcher_round files (e.g. .webp, .png, etc.)
            const files = fs.readdirSync(folderPath)
            files.forEach(file => {
              if (file.startsWith('ic_launcher.') || file.startsWith('ic_launcher_round.')) {
                fs.rmSync(path.join(folderPath, file), { force: true })
              }
            })
            
            // Write the new PNG files
            const iconPath = path.join(folderPath, 'ic_launcher.png')
            const iconRoundPath = path.join(folderPath, 'ic_launcher_round.png')
            fs.writeFileSync(iconPath, buffer)
            fs.writeFileSync(iconRoundPath, buffer)
          }
        })
        
        // CRITICAL: Remove Adaptive Icons (anydpi-v26) to force legacy icons
        const adaptiveDir = path.join(resDir, 'mipmap-anydpi-v26')
        if (fs.existsSync(adaptiveDir)) {
            fs.rmSync(adaptiveDir, { recursive: true, force: true })
        }
        
        delete configData.logo_base64; // Remove huge string
        event.reply('build-log', `Successfully processed custom logo from Base64.\n`)
      } catch (e) {
        event.reply('build-log', `Failed to decode custom logo: ${e.message}\n`)
      }
    } else {
      const logoPath = path.join(assetsDir, 'logo.png')
      if (fs.existsSync(logoPath)) {
        fs.rmSync(logoPath, { force: true })
      }
      event.reply('build-log', `No valid logo image provided.\n`);
    }

    if (configData.bg_base64) {
      try {
        const base64Data = configData.bg_base64.replace(/^data:image\/\w+;base64,/, "");
        const buffer = Buffer.from(base64Data, 'base64');
        fs.writeFileSync(path.join(assetsDir, 'bg.png'), buffer);
        configData.has_custom_bg = true;
        delete configData.bg_base64; // Remove so we don't save huge string in config.json
        event.reply('build-log', `Successfully decoded and saved background image from Base64.\n`);
      } catch (e) {
        event.reply('build-log', `Failed to decode background image: ${e.message}\n`);
      }
    } else {
      const bgPath = path.join(assetsDir, 'bg.png')
      if (fs.existsSync(bgPath)) {
        fs.rmSync(bgPath, { force: true })
      }
      event.reply('build-log', `No valid background image provided.\n`);
    }
  } catch (err) {
    console.error("Asset processing failed:", err)
  }

  // 2. Write the configuration & update strings.xml
  try {
    const stringsPath = path.join(workspaceDir, 'app', 'src', 'main', 'res', 'values', 'strings.xml')
    if (fs.existsSync(stringsPath)) {
      let stringsContent = fs.readFileSync(stringsPath, 'utf8')
      const appName = configData.app_name || "Uno_mind_wifi"
      const companyName = configData.company_name || "Arkstark innovations"
      
      stringsContent = stringsContent.replace(
        /<string name="app_name">.*?<\/string>/,
        `<string name="app_name">${appName}</string>`
      )
      stringsContent = stringsContent.replace(
        /<string name="company_name">.*?<\/string>/,
        `<string name="company_name">${companyName}</string>`
      )
      
      fs.writeFileSync(stringsPath, stringsContent, 'utf8')
      event.reply('build-log', `Successfully injected App Name: "${appName}" and Company Name: "${companyName}" into strings.xml.\n`)
    }
    
    fs.writeFileSync(configPath, JSON.stringify(configData, null, 2))
    event.reply('build-status', { step: 'config', message: 'Configuration injected successfully.', status: 'success' })
  } catch (err) {
    event.reply('build-status', { step: 'config', message: `Failed to inject config: ${err.message}`, status: 'error' })
    return
  }

  // 3. Setup SDK Environment
  const localPropPath = path.join(workspaceDir, 'local.properties')
  const os = require('os')
  let sdkPath = process.env.ANDROID_HOME
  const possiblePaths = [
    path.join(os.homedir(), 'AppData', 'Local', 'MosqueConnectBuilder', 'deps', 'android-sdk'),
    path.join(os.homedir(), 'Android', 'Sdk'), 
    path.join(os.homedir(), 'Android', 'sdk'),
    path.join(os.homedir(), 'AppData', 'Local', 'Android', 'Sdk')
  ]
  if (!sdkPath || !fs.existsSync(sdkPath)) {
    for (const p of possiblePaths) { if (fs.existsSync(p)) { sdkPath = p; break } }
  }
  if (sdkPath) fs.writeFileSync(localPropPath, `sdk.dir=${sdkPath.replace(/\\/g, '/')}\n`)

  const buildEnv = Object.assign({}, process.env)
  if (sdkPath) buildEnv.ANDROID_HOME = sdkPath
  
  // Custom Local JDK 17 setup
  const customJdkPath = path.join(os.homedir(), 'AppData', 'Local', 'MosqueConnectBuilder', 'deps', 'jdk17')
  if (fs.existsSync(customJdkPath)) {
    buildEnv.JAVA_HOME = customJdkPath
  } else if (!buildEnv.JAVA_HOME && process.platform !== 'win32') {
    buildEnv.JAVA_HOME = '/usr/lib/jvm/java-17-openjdk-amd64'
  }

  event.reply('build-status', { step: 'build', message: 'Starting Android compilation...', status: 'info' })
  
  if (process.platform !== 'win32') {
    try { fs.chmodSync(path.join(workspaceDir, 'gradlew'), '755') } catch (e) {}
  }

  const gradleCommand = process.platform === 'win32' ? 'gradlew.bat assembleRelease' : './gradlew assembleRelease'
  const buildProcess = exec(gradleCommand, { cwd: workspaceDir, env: buildEnv })

  buildProcess.stdout.on('data', (data) => event.reply('build-log', data))
  buildProcess.stderr.on('data', (data) => event.reply('build-log', data))

  buildProcess.on('close', (code) => {
    if (code === 0) {
      const compiledApkPath = path.join(workspaceDir, 'app', 'build', 'outputs', 'apk', 'release', 'app-release.apk')
      const finalDestPath = path.join(app.getPath('desktop'), 'Dashboard-app-optimized.apk')
      try {
        fs.cpSync(compiledApkPath, finalDestPath)
        event.reply('build-status', { step: 'done', message: `Build Complete! APK generated at:\n${finalDestPath}`, status: 'success' })
      } catch (err) {
        event.reply('build-status', { step: 'error', message: `Failed to copy APK: ${err.message}`, status: 'warning' })
      }
    } else {
      event.reply('build-status', { step: 'error', message: `Build failed with code ${code}.`, status: 'error' })
    }
  })
})
