<template>
  <div class="rich-editor">
    <div class="rich-toolbar">
      <button type="button" title="加粗" @mousedown.prevent @click="exec('bold')"><b>B</b></button>
      <button type="button" title="斜体" @mousedown.prevent @click="exec('italic')"><i>I</i></button>
      <button type="button" title="下划线" @mousedown.prevent @click="exec('underline')"><u>U</u></button>
      <button type="button" title="二级标题" @mousedown.prevent @click="exec('formatBlock', '<h2>')">H2</button>
      <button type="button" title="三级标题" @mousedown.prevent @click="exec('formatBlock', '<h3>')">H3</button>
      <button type="button" title="无序列表" @mousedown.prevent @click="exec('insertUnorderedList')">• 列表</button>
      <button type="button" title="有序列表" @mousedown.prevent @click="exec('insertOrderedList')">1. 列表</button>
      <button type="button" title="插入链接" @mousedown.prevent @click="insertLink">插入链接</button>
      <button type="button" title="插入图片" @mousedown.prevent @click="pickImage">插入图片</button>
      <button type="button" title="清除格式" @mousedown.prevent @click="clearFormat">清除格式</button>
      <span v-if="uploading" class="muted uploading">图片上传中…</span>
    </div>
    <div
      ref="editor"
      class="rich-body"
      :style="{ minHeight: minHeight + 'px' }"
      contenteditable="true"
      :data-placeholder="placeholder"
      @input="emitValue"
      @blur="onBlur"
      @paste="onPaste"
    ></div>
    <input ref="imgInput" type="file" accept="image/*" class="hidden-file" @change="onImagePicked" />
  </div>
</template>

<script setup>
import { onMounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { uploadFile } from '@/api/modules'

const props = defineProps({
  modelValue: { type: String, default: '' },
  placeholder: { type: String, default: '请输入内容' },
  minHeight: { type: Number, default: 180 }
})
const emit = defineEmits(['update:modelValue'])

const editor = ref(null)
const imgInput = ref(null)
const uploading = ref(false)
let lastHtml = ''

function render(v) {
  if (!editor.value) return
  const html = v || ''
  if (editor.value.innerHTML !== html) editor.value.innerHTML = html
  lastHtml = html
}

onMounted(() => render(props.modelValue))

watch(
  () => props.modelValue,
  (v) => {
    if (!editor.value) return
    if (document.activeElement === editor.value && (v || '') === lastHtml) return
    render(v)
  }
)

function emitValue() {
  if (!editor.value) return
  lastHtml = editor.value.innerHTML
  emit('update:modelValue', lastHtml)
}

function onBlur() {
  emitValue()
}

function exec(cmd, value) {
  if (!editor.value) return
  editor.value.focus()
  document.execCommand(cmd, false, value == null ? null : value)
  emitValue()
}

function insertHtmlAtEnd(html) {
  if (!editor.value) return
  editor.value.focus()
  const sel = window.getSelection()
  const range = sel && sel.rangeCount ? sel.getRangeAt(0) : null
  if (range && editor.value.contains(range.commonAncestorContainer)) {
    document.execCommand('insertHTML', false, html)
  } else {
    editor.value.innerHTML += html
  }
  emitValue()
}

async function insertLink() {
  try {
    const { value } = await ElMessageBox.prompt('请输入链接地址（http/https）', '插入链接', {
      confirmButtonText: '插入',
      cancelButtonText: '取消',
      inputPlaceholder: 'https://example.com',
      inputValidator: (v) => {
        const url = String(v || '').trim()
        if (!url) return '链接地址不能为空'
        if (!/^https?:\/\//i.test(url)) return '链接必须以 http:// 或 https:// 开头'
        return true
      }
    })
    const url = String(value || '').trim()
    if (!editor.value) return
    editor.value.focus()
    const sel = window.getSelection()
    const selected = sel && sel.rangeCount && !sel.isCollapsed ? sel.toString() : ''
    if (selected) {
      document.execCommand('createLink', false, url)
      const anchor = sel.anchorNode?.parentElement?.closest?.('a')
      if (anchor) {
        anchor.setAttribute('target', '_blank')
        anchor.setAttribute('rel', 'noopener')
      }
      emitValue()
    } else {
      insertHtmlAtEnd(
        `<a href="${escapeAttr(url)}" target="_blank" rel="noopener">${escapeHtml(url)}</a>`
      )
    }
  } catch (e) {
    /* 取消输入 */
  }
}

function pickImage() {
  if (imgInput.value) {
    imgInput.value.value = ''
    imgInput.value.click()
  }
}

async function onImagePicked(e) {
  const file = e.target.files && e.target.files[0]
  if (!file) return
  if (!file.type || !file.type.startsWith('image/')) {
    ElMessage.warning('请选择图片文件')
    return
  }
  uploading.value = true
  try {
    const res = await uploadFile(file, 'image')
    const url = res && (res.url || res.path)
    if (!url) {
      ElMessage.error('图片上传失败，未返回地址')
      return
    }
    insertHtmlAtEnd(`<img src="${escapeAttr(url)}" alt="学校图片">`)
  } finally {
    uploading.value = false
  }
}

function clearFormat() {
  exec('removeFormat')
  exec('formatBlock', '<p>')
}

function onPaste(e) {
  e.preventDefault()
  const text = (e.clipboardData || window.clipboardData)?.getData('text/plain') || ''
  document.execCommand('insertText', false, text)
  emitValue()
}

function escapeHtml(s) {
  return String(s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]))
}
function escapeAttr(s) {
  return escapeHtml(s)
}
</script>

<style scoped>
.rich-editor {
  width: 100%;
  border: 1px solid var(--el-border-color);
  border-radius: 6px;
  overflow: hidden;
  background: #fff;
}
.rich-toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  padding: 6px 8px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  background: var(--el-fill-color-light);
}
.rich-toolbar button {
  height: 28px;
  padding: 0 9px;
  border: 1px solid var(--el-border-color);
  border-radius: 4px;
  background: #fff;
  color: var(--el-text-color-regular);
  font-size: 12px;
  cursor: pointer;
  line-height: 26px;
}
.rich-toolbar button:hover {
  color: var(--el-color-primary);
  border-color: var(--el-color-primary);
}
.rich-body {
  padding: 10px 12px;
  outline: none;
  font-size: 14px;
  line-height: 1.7;
  color: var(--el-text-color-primary);
  word-break: break-word;
}
.rich-body:empty::before {
  content: attr(data-placeholder);
  color: var(--el-text-color-placeholder);
  pointer-events: none;
}
.rich-body :deep(img) {
  max-width: 100%;
  height: auto;
  border-radius: 6px;
}
.rich-body :deep(a) {
  color: var(--el-color-primary);
  text-decoration: underline;
}
.uploading {
  font-size: 12px;
  margin-left: 6px;
}
.hidden-file {
  display: none;
}
</style>
