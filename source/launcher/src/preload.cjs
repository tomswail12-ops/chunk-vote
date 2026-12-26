const { contextBridge, ipcRenderer } = require('electron');
const call = (name) => (...args) => ipcRenderer.invoke(name, ...args);
contextBridge.exposeInMainWorld('chaos', {
  init: call('init'), save: call('save'), connect: call('connect'), disconnect: call('disconnect'),
  play: call('play'), test: call('test'), fakeGift: call('fakeGift'), fakeChat: call('fakeChat'), fakeLikes: call('fakeLikes'), refreshGifts: call('refreshGifts'), openFolder: call('openFolder'),
  readSound: call('readSound'), addSound: call('addSound'), removeSound: call('removeSound'), speak: call('speak'), setVoiceKey: call('setVoiceKey'),
  updateState: call('updateState'), checkUpdate: call('checkUpdate'), installUpdate: call('installUpdate'),
  on: (fn) => ipcRenderer.on('event', (_e, type, data) => fn(type, data)),
});
