const { ipcRenderer } = require('electron')

const buildBtn = document.getElementById('buildBtn')
const btnText = document.querySelector('.btn-text')
const spinner = document.querySelector('.spinner')
const terminal = document.getElementById('terminal')
const statusBadge = document.getElementById('statusBadge')
const numTowersInput = document.getElementById('numTowers')
const towersContainer = document.getElementById('towersContainer')
const totalRoomsLabel = document.getElementById('totalRoomsLabel')

const MAX_TOTAL_ROOMS = 500
const MAX_TOWERS = 50

// --- Dynamic UI Logic ---

function renderTowers() {
  const count = Math.min(parseInt(numTowersInput.value) || 0, MAX_TOWERS)
  
  // Store existing values to preserve them during re-render
  const existingValues = []
  towersContainer.querySelectorAll('.tower-item').forEach(item => {
    const roomInputs = []
    item.querySelectorAll('.room-name-input').forEach(ri => roomInputs.push(ri.value))
    
    existingValues.push({
      name: item.querySelector('.tower-name-input').value,
      rooms: item.querySelector('.tower-rooms-input').value,
      roomNames: roomInputs
    })
  })

  towersContainer.innerHTML = ''
  
  for (let i = 0; i < count; i++) {
    const data = existingValues[i] || { name: `Tower ${i + 1}`, rooms: 1, roomNames: [] }

    const towerDiv = document.createElement('div')
    towerDiv.className = 'tower-item'
    towerDiv.innerHTML = `
      <div class="tower-header">
        <span class="tower-title">Tower ${i + 1}</span>
      </div>
      <div class="form-row">
        <div class="form-group">
          <label>Tower Name</label>
          <input type="text" class="tower-name-input" value="${data.name}" placeholder="e.g. Building A">
        </div>
        <div class="form-group">
          <label>Number of Rooms</label>
          <input type="number" class="tower-rooms-input" value="${data.rooms}" min="1" max="100">
        </div>
      </div>
      <div class="rooms-config-container">
        <label>Room Names</label>
        <div class="rooms-grid"></div>
      </div>
    `
    towersContainer.appendChild(towerDiv)
    renderRooms(towerDiv, data.roomNames)
  }
  calculateTotalRooms()
}

function renderRooms(towerItem, existingRoomNames = []) {
  const roomCount = parseInt(towerItem.querySelector('.tower-rooms-input').value) || 0
  const roomsGrid = towerItem.querySelector('.rooms-grid')
  roomsGrid.innerHTML = ''

  for (let j = 0; j < roomCount; j++) {
    const roomName = existingRoomNames[j] || `Room ${j + 1}`
    const roomInput = document.createElement('input')
    roomInput.type = 'text'
    roomInput.className = 'room-name-input'
    roomInput.value = roomName
    roomInput.placeholder = `Room ${j + 1}`
    roomsGrid.appendChild(roomInput)
  }
}

function calculateTotalRooms() {
  let total = 0
  towersContainer.querySelectorAll('.tower-rooms-input').forEach(input => {
    total += parseInt(input.value) || 0
  })
  
  totalRoomsLabel.textContent = `Total Rooms: ${total} / ${MAX_TOTAL_ROOMS}`
  totalRoomsLabel.style.color = (total > MAX_TOTAL_ROOMS) ? '#ef4444' : '#94a3b8'
  return total
}

// Initial render
renderTowers()

// Listeners
numTowersInput.addEventListener('change', renderTowers)
numTowersInput.addEventListener('input', renderTowers)

document.getElementById('companyName').addEventListener('input', (e) => {
  document.getElementById('appName').value = e.target.value
})

towersContainer.addEventListener('input', (e) => {
  if (e.target.classList.contains('tower-rooms-input')) {
    const towerItem = e.target.closest('.tower-item')
    renderRooms(towerItem)
    calculateTotalRooms()
  }
})

// --- Build Logic ---

buildBtn.addEventListener('click', () => {
  const totalRooms = calculateTotalRooms()
  const numTowers = parseInt(numTowersInput.value) || 0

  if (numTowers > MAX_TOWERS) { alert(`Maximum ${MAX_TOWERS} towers allowed.`); return }
  if (totalRooms > MAX_TOTAL_ROOMS) { alert(`Total rooms exceed the limit of ${MAX_TOTAL_ROOMS}.`); return }

  const towers = []
  towersContainer.querySelectorAll('.tower-item').forEach(item => {
    const roomDetails = []
    item.querySelectorAll('.room-name-input').forEach(ri => {
      roomDetails.push(ri.value)
    })
    
    towers.push({
      name: item.querySelector('.tower-name-input').value,
      room_count: parseInt(item.querySelector('.tower-rooms-input').value) || 0,
      room_names: roomDetails
    })
  })

  const logoFile = document.getElementById('logoPath').files[0]
  const bgFile = document.getElementById('bgPath').files[0]

  const getBase64 = (file) => {
    return new Promise((resolve, reject) => {
      if (!file) {
        resolve(null)
        return
      }
      const reader = new FileReader()
      reader.onload = (e) => resolve(e.target.result)
      reader.onerror = () => reject(new Error("Failed to read image file"))
      reader.readAsDataURL(file)
    })
  }

  buildBtn.disabled = true
  btnText.textContent = "Building..."
  spinner.classList.remove('hidden')
  terminal.innerHTML = ''
  updateBadge('info', 'Building')

  Promise.all([getBase64(logoFile), getBase64(bgFile)])
    .then(([logoBase64, bgBase64]) => {
      const configData = {
        company_name: document.getElementById('companyName').value,
        app_name: document.getElementById('appName').value,
        logo_base64: logoBase64,
        bg_base64: bgBase64,
        orientation: document.getElementById('orientation').value,
        num_towers: numTowers,
        direct_relays: parseInt(document.getElementById('directRelays').value) || 0,
        enable_master_key: document.getElementById('masterKey').checked,
        username: "admin",
        password: "admin123",
        wifi_ssid: document.getElementById('wifiSsid').value,
        wifi_pass: document.getElementById('wifiPass').value,
        esp_ip: document.getElementById('espIp').value,
        towers: towers,
        timestamp: new Date().toISOString()
      }
      ipcRenderer.send('build-apk', configData)
    })
    .catch((err) => {
      alert(err.message)
      buildBtn.disabled = false
      btnText.textContent = "Build APK"
      spinner.classList.add('hidden')
      updateBadge('error', 'Failed')
    })
})

ipcRenderer.on('build-status', (event, data) => {
  appendLog(`>>> ${data.message}\n`, data.status === 'error' ? 'red' : (data.status === 'success' ? '#34d399' : '#60a5fa'))
  if (data.step === 'done' || data.step === 'error') {
    buildBtn.disabled = false
    btnText.textContent = "Build APK"
    spinner.classList.add('hidden')
    updateBadge(data.status, data.step === 'done' ? 'Success' : 'Failed')
  }
})

ipcRenderer.on('build-log', (event, data) => {
  let text = ''
  if (typeof data === 'string') {
    text = data
  } else if (data instanceof ArrayBuffer || ArrayBuffer.isView(data)) {
    text = new TextDecoder().decode(data)
  } else {
    try {
      text = new TextDecoder().decode(new Uint8Array(data))
    } catch (e) {
      text = String(data)
    }
  }
  appendLog(text)
})

function appendLog(text, color = null) {
  const span = document.createElement('span')
  span.textContent = text
  if (color) span.style.color = color
  terminal.appendChild(span)
  terminal.scrollTop = terminal.scrollHeight
}

function updateBadge(type, text) {
  statusBadge.className = `badge ${type}`
  statusBadge.textContent = text
}
