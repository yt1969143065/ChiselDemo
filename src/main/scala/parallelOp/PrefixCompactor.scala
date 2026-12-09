package parallelOp

import chisel3._
import chisel3.util._
import _root_.circt.stage.ChiselStage

/**
 * 基于 ParallelOp.prefix 的多发射数据压缩器 / 批量入队对齐器
 *
 * 典型应用场景：
 * 超标量 CPU 取指/译码/发射级中，每拍同时有 n 条通道输入（部分通道可能无效形成“气泡”），
 * 本模块在一拍内将所有有效数据按原有顺序紧凑压缩到低位输出槽位，并输出有效总数 validCount，
 * 便于直接批量写入多端口 FIFO / ROB（队尾指针直接 tail := tail + validCount）。
 *
 * 示例（n = 4）：
 *   输入 valid = [1, 0, 1, 1], data = [A, X, B, C]
 *   前缀和     = [1, 1, 2, 3]
 *   输出 valid = [1, 1, 1, 0], data = [A, B, C, 0], validCount = 3
 */
class PrefixCompactor(n: Int = 4, dataWidth: Int = 32) extends Module {
  require(n >= 1, "n must be >= 1")
  require(dataWidth >= 1, "dataWidth must be >= 1")

  val cntWidth: Int = log2Ceil(n + 1)

  val io = IO(new Bundle {
    val in         = Input(Vec(n, Valid(UInt(dataWidth.W))))
    val out        = Output(Vec(n, Valid(UInt(dataWidth.W))))
    val validCount = Output(UInt(cntWidth.W))
  })

  // 1. 使用 ParallelOp.prefix 计算有效位并行前缀和：prefixSum(i) = in[0..i] 中有效通道数
  val validBits = io.in.map(x => Mux(x.valid, 1.U(cntWidth.W), 0.U(cntWidth.W)))
  val prefixSum = ParallelOp.prefix(validBits, (a: UInt, b: UInt) => a + b)

  // 有效元素总数（用于更新下游多端口队列的尾指针）
  io.validCount := prefixSum.last

  // 2. 压缩路由：输入 i 落在输出槽 j，当且仅当 in(i).valid 且 prefixSum(i) === (j + 1)
  //    因为 prefixSum(i) <= i + 1，输出槽 j 只需从 i = j .. n-1 中选择（上三角 Crossbar）
  for (j <- 0 until n) {
    val candidates = (j until n).map { i =>
      val hit = io.in(i).valid && (prefixSum(i) === (j + 1).U)
      (hit, io.in(i).bits)
    }
    io.out(j).valid := io.validCount > j.U
    io.out(j).bits  := ParallelMux(candidates)
  }
}

object PrefixCompactor extends App {
  ChiselStage.emitSystemVerilogFile(
    new PrefixCompactor(n = 4, dataWidth = 32),
    args = Array("--target-dir", "gen") ++ args,
    firtoolOpts = Array(
      "-disable-all-randomization",
      "-strip-debug-info",
      "-default-layer-specialization=enable"
    )
  )
}
