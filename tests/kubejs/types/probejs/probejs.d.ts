// ProbeJS 会为同样的名字生成自己的声明。两份同时存在时，示例仍然要能通过检查。
declare class ContactKubeJSPlugin {
  static [name: string]: any
}
declare global {
  const ContactQuests: typeof ContactKubeJSPlugin
  namespace ContactEvents {
    function quests(handler: (event: any) => void): void
    function mailReceived(handler: (event: any) => void): void
    function tagUnlocked(handler: (event: any) => void): void
  }
}
export {}
