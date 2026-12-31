uniffi::setup_scaffolding!();

#[uniffi::export]
pub fn add(left: u64, right: u64) -> u64 {
    left + right
}

#[uniffi::export(callback_interface)]
pub trait MyMathInterface: Send + Sync {
    fn sum(&self, arr: Vec<i32>) -> i32;
}

#[uniffi::export]
pub fn get_obj(math: Box<dyn MyMathInterface>) -> i32 {
    math.sum(vec![0, 1, 2, 3, 4, 5])
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn it_works() {
        let result = add(2, 2);
        assert_eq!(result, 4);
    }
}
