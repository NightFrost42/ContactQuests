import {$QuestStateEventJS, $QuestStateEventJS$Type} from "packages/com/creeperyang/contactquests/compat/kubejs/$QuestStateEventJS"
import {$ContactKubeJSPlugin$RegisterReplacersEvent, $ContactKubeJSPlugin$RegisterReplacersEvent$Type} from "packages/com/creeperyang/contactquests/compat/kubejs/$ContactKubeJSPlugin$RegisterReplacersEvent"
import {$QuestBatchJS, $QuestBatchJS$Type} from "packages/com/creeperyang/contactquests/compat/kubejs/$QuestBatchJS"
import {$MailReceivedEventJS, $MailReceivedEventJS$Type} from "packages/com/creeperyang/contactquests/compat/kubejs/$MailReceivedEventJS"

declare global {
export namespace ContactEvents {
function mutexChanged(handler: (event: $QuestStateEventJS) => void): void
function registerReplacers(handler: (event: $ContactKubeJSPlugin$RegisterReplacersEvent) => void): void
function quests(handler: (event: $QuestBatchJS) => void): void
function mailReceived(handler: (event: $MailReceivedEventJS) => void): void
function tagUnlocked(handler: (event: $QuestStateEventJS) => void): void
function scriptBlockChanged(handler: (event: $QuestStateEventJS) => void): void
}
}
