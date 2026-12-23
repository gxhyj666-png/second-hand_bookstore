import { ref } from 'vue'
import { academicContext } from '@/api/modules'

const context = ref({
  schoolId: null,
  schoolName: '',
  level: 'SCHOOL',
  restricted: false,
  collegeId: null,
  collegeName: '',
  colleges: []
})
let loaded = false

/** 教务端身份上下文：学校名称、校级/院级（restricted 为院级）、可选学院。 */
export function useAcademicContext() {
  async function ensure(force = false) {
    if (!loaded || force) {
      context.value = (await academicContext()) || context.value
      loaded = true
    }
    return context.value
  }
  return { context, ensure }
}
