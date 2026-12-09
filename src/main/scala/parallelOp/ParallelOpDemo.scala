package parallelOp

import chisel3._
import _root_.circt.stage.ChiselStage

/** 示例：使用 ParallelReduceModule 模板快速生成 8 输入 16 位树形并行加法器 */
object ParallelAddTree extends App {
  ChiselStage.emitSystemVerilogFile(
    new ParallelReduceModule(UInt(16.W), n = 8, modName = Some("ParallelAddTree"), preserveTree = true)(_ + _),
    args = Array("--target-dir", "gen") ++ args,
    firtoolOpts = Array(
      "-disable-all-randomization",
      "-strip-debug-info",
      "-default-layer-specialization=enable"
    )
  )
}

/** 示例：使用 ParallelReduceModule 模板快速生成 8 输入 16 位树形并行求最大值电路 */
object ParallelMaxTree extends App {
  ChiselStage.emitSystemVerilogFile(
    new ParallelReduceModule(UInt(16.W), n = 8, modName = Some("ParallelMaxTree"))((a, b) => Mux(a >= b, a, b)),
    args = Array("--target-dir", "gen") ++ args,
    firtoolOpts = Array(
      "-disable-all-randomization",
      "-strip-debug-info",
      "-default-layer-specialization=enable"
    )
  )
}
