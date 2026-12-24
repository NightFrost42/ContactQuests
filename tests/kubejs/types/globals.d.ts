// 示例用到的 KubeJS 全局对象，只写检查所需的部分。
declare namespace ServerEvents {
  function loaded(handler: (event: { readonly server: any }) => void): void
  function tick(handler: (event: { readonly server: any }) => void): void
}
declare const Item: { of(id: string, count?: number): any }
declare const console: { log(...values: any[]): void }
