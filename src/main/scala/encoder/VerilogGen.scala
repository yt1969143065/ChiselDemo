package encoder

import chisel3.RawModule
import _root_.circt.stage.ChiselStage

object VerilogGen {
  private val defaultFirtoolOpts = Array(
    "-disable-all-randomization",
    "-strip-debug-info",
    "-default-layer-specialization=enable"
  )

  /** 统一的 SystemVerilog 生成入口，默认输出到 gen/ 目录 */
  def emit(gen: => RawModule, args: Array[String] = Array.empty): Unit = {
    ChiselStage.emitSystemVerilogFile(
      gen,
      args = Array("--target-dir", "gen") ++ args,
      firtoolOpts = defaultFirtoolOpts
    )
  }
}
