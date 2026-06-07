const fs = require('fs')
const path = require('path')
const { exec } = require('child_process')
const os = require('os')

const sourceAndroidDir = path.join(__dirname, 'android_project')
const workspaceDir = path.join(os.homedir(), '.config', 'builder_dashboard_test')

console.log("Preparing workspace...")
if (fs.existsSync(workspaceDir)) {
  fs.rmSync(workspaceDir, { recursive: true, force: true })
}
fs.cpSync(sourceAndroidDir, workspaceDir, { recursive: true })

const configData = {
    company_name: "Test Company",
    default_towers: 2,
    default_direct: 4,
    default_total_relays: 20
}
const configPath = path.join(workspaceDir, 'app', 'src', 'main', 'assets', 'config.json')
fs.writeFileSync(configPath, JSON.stringify(configData, null, 2))

const localPropPath = path.join(workspaceDir, 'local.properties')
let sdkPath = process.env.ANDROID_HOME
const possiblePaths = [
  path.join(os.homedir(), 'Android', 'Sdk'),
  path.join(os.homedir(), 'Android', 'sdk')
]

if (!sdkPath || !fs.existsSync(sdkPath)) {
  for (const p of possiblePaths) {
    if (fs.existsSync(p)) {
      sdkPath = p
      break
    }
  }
}

if (sdkPath) {
  fs.writeFileSync(localPropPath, `sdk.dir=${sdkPath}\n`)
}

const buildEnv = Object.assign({}, process.env)
if (sdkPath) buildEnv.ANDROID_HOME = sdkPath
if (!buildEnv.JAVA_HOME && process.platform !== 'win32') {
  buildEnv.JAVA_HOME = '/usr/lib/jvm/java-17-openjdk-amd64'
}

if (process.platform !== 'win32') {
  fs.chmodSync(path.join(workspaceDir, 'gradlew'), '755')
}

console.log(`Using SDK Path: ${sdkPath}`)
console.log("Running gradlew...")
const buildProcess = exec('./gradlew assembleRelease', { cwd: workspaceDir, env: buildEnv })

buildProcess.stdout.on('data', (data) => {
  process.stdout.write(data)
})

buildProcess.stderr.on('data', (data) => {
  process.stderr.write(data)
})

buildProcess.on('close', (code) => {
  console.log(`Process exited with code: ${code}`)
})
