import { getData, postData } from './http'
import type { PageResult, PublishTargetPayload, Task, TaskBatchResult, TaskQuery } from './types'

function cleanParams(query: TaskQuery): Record<string, unknown> {
  return {
    page: query.page,
    size: query.size,
    status: query.status || undefined,
    type: query.type || undefined,
  }
}

export const taskApi = {
  list: (query: TaskQuery) => getData<PageResult<Task>>('/tasks', cleanParams(query)),
  get: (id: number) => getData<Task>(`/tasks/${id}`),
  createPublish: (payload: PublishTargetPayload) => postData<TaskBatchResult>('/tasks/publish', payload),
  createDelist: (payload: PublishTargetPayload) => postData<TaskBatchResult>('/tasks/delist', payload),
  retry: (id: number) => postData<Task>(`/tasks/${id}/retry`),
}
