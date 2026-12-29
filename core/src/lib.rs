uniffi::setup_scaffolding!();

#[uniffi::export]
pub fn add(left: u64, right: u64) -> u64 {
    left + right
}

#[uniffi::export(callback_interface)]
pub trait MyMathInterface {
    fn sum(&self, arr: Vec<i32>) -> i32;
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
