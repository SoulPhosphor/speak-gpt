/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 **************************************************************************/

package org.teslasoft.assistant.preferences.memory.enforcer

import org.teslasoft.assistant.preferences.memory.RetrievalPolicy

/**
 * The enforcer's operating defaults. Only the retrieval policy remains — it is
 * neutral machinery (top-k, scoring weights, budgets), not content, and only
 * ever fills an EMPTY policy row.
 *
 * The five pre-written "modes" that used to live here were DELETED (owner
 * decision, `owner_approved_rules.md` §15): no AI pre-authors memory content,
 * and modes are content. The store now ships with NO modes; the modes table
 * stays dormant and empty until the user (or a future Phase 6 proposal they
 * approve) fills it. Existing origin='system' mode rows are purged once at
 * store open (see `MemoryStore.onOpen`).
 *
 * Stage 3.4 pruned the `always_include` list and `mode_threshold` from the
 * default: nothing is always included any more (§10 — the always-load flag,
 * owner portrait, directives and entity summaries are all retired from
 * assembly) and no mode is ever detected. Old stores keep their existing
 * policy JSON — the parser simply ignores keys it no longer reads.
 */
object DefaultOperatingData {

    /** Matches the schema's retrieval_policy object; the enforcer-specific
     *  memory_char_budget knob is an optional extension the parser falls back
     *  on when absent, so imported policies keep working. */
    const val DEFAULT_POLICY_JSON: String = """{
  "top_k": ${RetrievalPolicy.DEFAULT_TOP_K},
  "weights": {"similarity": ${RetrievalPolicy.DEFAULT_W_SIM}, "importance": ${RetrievalPolicy.DEFAULT_W_IMP}, "recency": ${RetrievalPolicy.DEFAULT_W_REC}},
  "memory_char_budget": ${PromptAssembler.DEFAULT_CHAR_BUDGET}
}"""
}
